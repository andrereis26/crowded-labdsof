package com.crowded.core.event.application.service;

import com.crowded.core.event.application.dto.DraftAlertCommand;
import com.crowded.core.event.domain.model.AlertDraft;
import com.crowded.core.event.domain.model.AlertFacts;
import com.crowded.core.event.domain.model.AlertMessage;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.model.FreshnessPolicy;
import com.crowded.core.event.domain.repository.AlertDrafter;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.event.domain.repository.OpenIncidentRepository;
import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.NotFoundException;
import com.crowded.core.shared.domain.exception.RuleViolationException;
import com.crowded.core.shared.domain.exception.TooManyRequestsException;
import com.crowded.core.shared.domain.exception.UnavailableException;
import com.crowded.core.shared.domain.repository.RateLimiter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Asks the AI for an alert draft from a member's brief and the event's current facts (ADR 0025). It
 * calls the provider once, with a timeout and without retries, keeps the answer only when it
 * follows the draft's schema, and stores and sends nothing: the member reviews the draft and sends
 * it as an alert. Nothing from the brief or the answer is logged, only the outcome and the
 * duration.
 */
@Service
public class AlertDraftService implements AutoCloseable {

  static final String TIMER = "crowded.alerts.drafts";

  private static final Logger log = LoggerFactory.getLogger(AlertDraftService.class);

  private static final Duration RATE_LIMIT_WINDOW = Duration.ofHours(1);
  private static final JsonMapper STRICT =
      JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
  private static final TypeReference<Map<String, Object>> OBJECT = new TypeReference<>() {};

  /** How a request for a draft ended, as the metric's tag. */
  private enum Outcome {
    DRAFTED,
    UNAVAILABLE,
    TIMEOUT,
    INVALID_OUTPUT
  }

  private final EventRepository events;
  private final OpenIncidentRepository incidents;
  private final EventAccess access;
  private final AlertDrafter drafter;
  private final RateLimiter limiter;
  private final FreshnessPolicy freshness;
  private final Clock clock;
  private final MeterRegistry meters;
  private final Duration timeout;
  private final int draftsPerUser;
  private final int draftsPerOrganization;
  private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

  AlertDraftService(
      EventRepository events,
      OpenIncidentRepository incidents,
      EventAccess access,
      AlertDrafter drafter,
      RateLimiter limiter,
      FreshnessPolicy freshness,
      Clock clock,
      MeterRegistry meters,
      @Value("${crowded.ai.alert-draft-timeout:10s}") Duration timeout,
      @Value("${crowded.rate-limits.alert-drafts-per-user:30}") int draftsPerUser,
      @Value("${crowded.rate-limits.alert-drafts-per-organization:100}")
          int draftsPerOrganization) {
    this.events = events;
    this.incidents = incidents;
    this.access = access;
    this.drafter = drafter;
    this.limiter = limiter;
    this.freshness = freshness;
    this.clock = clock;
    this.meters = meters;
    this.timeout = timeout;
    this.draftsPerUser = draftsPerUser;
    this.draftsPerOrganization = draftsPerOrganization;
  }

  /**
   * A draft for the command's brief and the event's current facts.
   *
   * @throws RuleViolationException when the brief is blank or longer than an alert's message, which
   *     it starts when the member writes the alert by hand
   * @throws NotFoundException when the event does not exist
   * @throws NotAllowedException when the user is not an active member of its organization
   * @throws ConflictException when the event is cancelled or ended
   * @throws TooManyRequestsException when the user or the organization asked for too many drafts
   *     this hour
   * @throws UnavailableException with {@code AI_UNAVAILABLE} when the AI is not configured, down,
   *     too slow or answers outside the schema, so the member writes the alert by hand
   */
  public AlertDraft draft(DraftAlertCommand command) {
    String brief = new AlertMessage(command.brief()).text();
    Event event =
        events
            .findById(command.eventId())
            .orElseThrow(() -> new NotFoundException("EVENT_NOT_FOUND", "There is no such event."));
    access.checkManager(command.userId(), event);
    AlertFacts facts =
        event.factsForAlert(incidents.findByEvent(event.getId()), freshness, clock.instant());
    limit("alert-draft:user:" + command.userId(), draftsPerUser);
    limit("alert-draft:organization:" + event.getOrganizationId(), draftsPerOrganization);

    long start = System.nanoTime();
    Optional<AlertDraft> draft = Optional.empty();
    Outcome outcome;
    try {
      draft =
          parse(call(brief, facts)).flatMap(fields -> AlertDraft.fromProviderFields(fields, facts));
      outcome = draft.isPresent() ? Outcome.DRAFTED : Outcome.INVALID_OUTPUT;
    } catch (TimeoutException e) {
      outcome = Outcome.TIMEOUT;
    } catch (ExecutionException e) {
      outcome = Outcome.UNAVAILABLE;
    }
    record(outcome, System.nanoTime() - start, event.getId(), command.userId());
    return draft.orElseThrow(
        () ->
            new UnavailableException(
                "AI_UNAVAILABLE", "The AI cannot write a draft now. Write the alert yourself."));
  }

  /** The provider's answer, given up on after the timeout. */
  private String call(String brief, AlertFacts facts) throws TimeoutException, ExecutionException {
    Future<String> call = executor.submit(() -> drafter.draft(brief, facts));
    try {
      return call.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      call.cancel(true);
      throw e;
    } catch (InterruptedException e) {
      call.cancel(true);
      Thread.currentThread().interrupt();
      throw new ExecutionException(e);
    }
  }

  /** The answer's fields, or empty when it is not exactly one JSON object. */
  private static Optional<Map<String, Object>> parse(String answer) {
    if (answer == null || answer.isBlank()) {
      return Optional.empty();
    }
    try {
      return Optional.ofNullable(STRICT.readValue(answer, OBJECT));
    } catch (JacksonException e) {
      return Optional.empty();
    }
  }

  private void limit(String key, int limit) {
    if (!limiter.tryAcquire(key, limit, RATE_LIMIT_WINDOW)) {
      log.warn("Refused an alert draft: rate limit {}", key);
      throw new TooManyRequestsException(
          "RATE_LIMITED", "Too many attempts. Try again in a few minutes.");
    }
  }

  private void record(Outcome outcome, long elapsed, UUID eventId, UUID userId) {
    Timer.builder(TIMER)
        .description("AI alert drafts, by outcome")
        .tag("outcome", outcome.name())
        .register(meters)
        .record(elapsed, TimeUnit.NANOSECONDS);
    log.info(
        "Alert draft finished: outcome={}, durationMs={}, event={}, user={}",
        outcome,
        TimeUnit.NANOSECONDS.toMillis(elapsed),
        eventId,
        userId);
  }

  @Override
  public void close() {
    executor.close();
  }
}
