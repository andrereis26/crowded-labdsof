package com.crowded.core.report.application.service;

import com.crowded.core.connection.domain.repository.ConnectionRepository;
import com.crowded.core.event.domain.model.Coordinates;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.report.application.dto.AnswerConfirmationCommand;
import com.crowded.core.report.application.dto.ConfirmationPrompt;
import com.crowded.core.report.domain.model.Confirmation;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.repository.ConfirmationPromptRepository;
import com.crowded.core.report.domain.repository.ConfirmationRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.NotFoundException;
import com.crowded.core.shared.domain.exception.TooManyRequestsException;
import com.crowded.core.shared.domain.repository.RateLimiter;
import com.crowded.core.user.domain.model.User;
import com.crowded.core.user.domain.repository.UserRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Participants' answers about other participants' reports. Logs never name who answered together
 * with the report, so answers stay anonymous (SR-016).
 */
@Service
public class ConfirmationService {

  private static final Logger log = LoggerFactory.getLogger(ConfirmationService.class);

  private static final Duration RATE_WINDOW = Duration.ofHours(1);

  private final ReportRepository reports;
  private final EventRepository events;
  private final UserRepository users;
  private final ConnectionRepository connections;
  private final ConfirmationRepository confirmations;
  private final ConfirmationPromptRepository prompts;
  private final ConfidenceService confidence;
  private final RateLimiter limiter;
  private final int answersPerHour;
  private final Clock clock;
  private final MeterRegistry meters;

  ConfirmationService(
      ReportRepository reports,
      EventRepository events,
      UserRepository users,
      ConnectionRepository connections,
      ConfirmationRepository confirmations,
      ConfirmationPromptRepository prompts,
      ConfidenceService confidence,
      RateLimiter limiter,
      @Value("${crowded.rate-limits.confirmations-per-user:30}") int answersPerHour,
      Clock clock,
      MeterRegistry meters) {
    this.reports = reports;
    this.events = events;
    this.users = users;
    this.connections = connections;
    this.confirmations = confirmations;
    this.prompts = prompts;
    this.confidence = confidence;
    this.limiter = limiter;
    this.answersPerHour = answersPerHour;
    this.clock = clock;
    this.meters = meters;
  }

  /**
   * Records the participant's answer about a report they were asked to confirm.
   *
   * @throws NotFoundException when the report does not exist
   * @throws NotAllowedException when the user is not a participant connected to the event, sent the
   *     report, was not asked, or is not near the venue
   * @throws TooManyRequestsException when they answered too much in the last hour
   * @throws com.crowded.core.shared.domain.exception.ConflictException when they already answered,
   *     or the event is cancelled or ended
   * @throws com.crowded.core.shared.domain.exception.RuleViolationException when the location is
   *     missing
   */
  @Transactional
  public void answer(AnswerConfirmationCommand command) {
    Report report = report(command.reportId());
    Event event = event(report);
    checkConnectedParticipant(command.userId(), event);
    if (!limiter.tryAcquire("confirmations:" + command.userId(), answersPerHour, RATE_WINDOW)) {
      log.warn("Refused an answer about report {}: too many in the last hour", report.getId());
      count("crowded.confirmations.refused", "reason", "rate_limited");
      throw new TooManyRequestsException(
          "RATE_LIMITED", "You sent too many answers. Try again later.");
    }
    Confirmation confirmation =
        report.confirm(
            event,
            command.userId(),
            prompts.wasAsked(report.getId(), command.userId()),
            confirmations.findAnswer(report.getId(), command.userId()).isPresent(),
            command.answer(),
            Coordinates.ofNullable(command.latitude(), command.longitude()),
            clock.instant());
    confirmations.add(confirmation);
    confidence.answered(report, event);
    count("crowded.confirmations.answered", "answer", confirmation.getAnswer().name());
    log.info(
        "Recorded a {} answer about report {} at event {}",
        confirmation.getAnswer(),
        report.getId(),
        event.getId());
  }

  /**
   * The report a participant was asked to confirm, with their answer if they gave one.
   *
   * @throws NotFoundException when there is no such report, or the user was not asked about it
   */
  @Transactional(readOnly = true)
  public ConfirmationPrompt prompt(UUID userId, UUID reportId) {
    if (!prompts.wasAsked(reportId, userId)) {
      throw notFound();
    }
    Report report = report(reportId);
    Event event = event(report);
    return new ConfirmationPrompt(
        report.getId(),
        event.getId(),
        event.getProfile().name(),
        report.getCategoryCode(),
        report.getDetail().crowdLevel(),
        report.getDetail().queuePoint(),
        report.getDetail().waitMinutes(),
        report.getReportedAt(),
        confirmations.findAnswer(reportId, userId).orElse(null));
  }

  private void checkConnectedParticipant(UUID userId, Event event) {
    boolean participant =
        users.findById(userId).map(User::isParticipant).orElse(false)
            && connections.isConnected(userId, event.getId());
    if (!participant) {
      log.warn("Refused an answer at event {}: not a connected participant", event.getId());
      count("crowded.access.refused", "access", "confirmation");
      throw new NotAllowedException(
          "NOT_CONNECTED", "Only participants connected to this event can answer.");
    }
  }

  private Report report(UUID reportId) {
    return reports.findById(reportId).orElseThrow(ConfirmationService::notFound);
  }

  private Event event(Report report) {
    return events.findById(report.getEventId()).orElseThrow(ConfirmationService::notFound);
  }

  private static NotFoundException notFound() {
    return new NotFoundException("REPORT_NOT_FOUND", "There is no such report.");
  }

  private void count(String name, String tag, String value) {
    Counter.builder(name).tag(tag, value).register(meters).increment();
  }
}
