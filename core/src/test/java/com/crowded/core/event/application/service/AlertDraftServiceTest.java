package com.crowded.core.event.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.crowded.core.connection.domain.repository.ConnectionRepository;
import com.crowded.core.event.application.dto.DraftAlertCommand;
import com.crowded.core.event.domain.model.AlertDraft;
import com.crowded.core.event.domain.model.AlertFacts;
import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.model.EventState;
import com.crowded.core.event.domain.model.EventStatus;
import com.crowded.core.event.domain.model.FreshnessPolicy;
import com.crowded.core.event.domain.model.InformationKind;
import com.crowded.core.event.domain.model.OpenIncident;
import com.crowded.core.event.domain.model.Provenance;
import com.crowded.core.event.domain.model.Schedule;
import com.crowded.core.event.domain.model.StoredEvents;
import com.crowded.core.event.domain.model.Venue;
import com.crowded.core.event.domain.repository.AlertDrafter;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.event.domain.repository.OpenIncidentRepository;
import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.DomainException;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.NotFoundException;
import com.crowded.core.shared.domain.exception.RuleViolationException;
import com.crowded.core.shared.domain.exception.TooManyRequestsException;
import com.crowded.core.shared.domain.exception.UnavailableException;
import com.crowded.core.shared.domain.repository.RateLimiter;
import com.crowded.core.user.domain.model.Role;
import com.crowded.core.user.domain.model.User;
import com.crowded.core.user.domain.repository.UserRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AlertDraftServiceTest {

  private static final Instant NOW = Instant.parse("2026-11-20T21:00:00Z");
  private static final UUID ORGANIZATION = UUID.randomUUID();
  private static final UUID MEMBER = UUID.randomUUID();
  private static final List<OpenIncident> INCIDENTS =
      List.of(new OpenIncident("Entrada Sul muito lotada", NOW.minusSeconds(900)));
  private static final FreshnessPolicy FRESHNESS =
      new FreshnessPolicy(
          Map.of(
              InformationKind.CROWD, Duration.ofMinutes(30),
              InformationKind.QUEUE, Duration.ofMinutes(20),
              InformationKind.ESTIMATE, Duration.ofMinutes(20),
              InformationKind.WEATHER, Duration.ofHours(6)));

  private final EventRepository events = mock(EventRepository.class);
  private final OpenIncidentRepository incidents = mock(OpenIncidentRepository.class);
  private final UserRepository users = mock(UserRepository.class);
  private final RateLimiter limiter = mock(RateLimiter.class);
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final List<String> briefs = new ArrayList<>();
  private final List<AlertFacts> given = new ArrayList<>();
  private AlertDrafter answer = (brief, facts) -> "{\"message\": \"Porta B fechada. Usem a C.\"}";
  private Event event =
      StoredEvents.restore(UUID.randomUUID(), ORGANIZATION, state(EventStatus.ONGOING));
  private AlertDraftService service;

  @BeforeEach
  void startTheService() {
    service =
        new AlertDraftService(
            events,
            incidents,
            new EventAccess(events, users, mock(ConnectionRepository.class), meters),
            (brief, facts) -> {
              briefs.add(brief);
              given.add(facts);
              return answer.draft(brief, facts);
            },
            limiter,
            FRESHNESS,
            Clock.fixed(NOW, ZoneOffset.UTC),
            meters,
            Duration.ofMillis(300),
            30,
            100);
    when(events.findById(event.getId())).thenAnswer(call -> Optional.of(event));
    when(users.findById(MEMBER))
        .thenReturn(
            Optional.of(User.restore(MEMBER, ORGANIZATION, Role.ORGANIZATION_MEMBER, true)));
    when(incidents.findByEvent(event.getId())).thenReturn(INCIDENTS);
    when(limiter.tryAcquire(anyString(), anyInt(), eq(Duration.ofHours(1)))).thenReturn(true);
  }

  @AfterEach
  void stopTheService() {
    service.close();
  }

  @Test
  void draftsTheMessageFromTheBriefAndTheEventsCurrentFacts() {
    event.publishCrowdLevel(CrowdLevel.HIGH, null, Provenance.organization("Ribeira Live", NOW));

    AlertDraft draft = service.draft(command("  Porta B fechada, usar C  "));

    assertThat(draft.message()).isEqualTo("Porta B fechada. Usem a C.");
    assertThat(draft.facts().crowd().level()).isEqualTo(CrowdLevel.HIGH);
    assertThat(draft.facts().openIncidents()).isEqualTo(INCIDENTS);
    assertThat(briefs).containsExactly("Porta B fechada, usar C");
    assertThat(given).containsExactly(draft.facts());
    assertThat(count("DRAFTED")).isOne();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "Porta B fechada.",
        "{\"message\": \"Evacuem.\", \"action\": \"send_alert\"}",
        "{\"message\": \"Evacuem.\"} {\"message\": \"Outra.\"}",
        "[\"Evacuem.\"]",
        "{\"message\": null}"
      })
  void discardsAnAnswerOutsideTheSchemaSoTheMemberWritesTheAlert(String raw) {
    answer = (brief, facts) -> raw;

    assertRefused(
        () -> service.draft(command("Porta B")), UnavailableException.class, "AI_UNAVAILABLE");
    assertThat(count("INVALID_OUTPUT")).isOne();
  }

  @Test
  void letsTheMemberWriteTheAlertWhenTheAiIsDown() {
    answer =
        (brief, facts) -> {
          throw new IllegalStateException("No AI provider is configured");
        };

    assertRefused(
        () -> service.draft(command("Porta B")), UnavailableException.class, "AI_UNAVAILABLE");
    assertThat(count("UNAVAILABLE")).isOne();
  }

  @Test
  void givesUpOnAnAiSlowerThanTheTimeout() {
    CountDownLatch never = new CountDownLatch(1);
    answer =
        (brief, facts) -> {
          try {
            never.await();
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
          return "{\"message\": \"Tarde demais.\"}";
        };

    long start = System.nanoTime();
    assertRefused(
        () -> service.draft(command("Porta B")), UnavailableException.class, "AI_UNAVAILABLE");

    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
    assertThat(count("TIMEOUT")).isOne();
  }

  @Test
  void refusesMoreDraftsThanTheUsersOrTheOrganizationsLimitBeforeAskingTheAi() {
    when(limiter.tryAcquire(startsWith("alert-draft:user:"), eq(30), eq(Duration.ofHours(1))))
        .thenReturn(false);
    assertRefused(
        () -> service.draft(command("Porta B")), TooManyRequestsException.class, "RATE_LIMITED");

    when(limiter.tryAcquire(startsWith("alert-draft:user:"), eq(30), eq(Duration.ofHours(1))))
        .thenReturn(true);
    when(limiter.tryAcquire(
            eq("alert-draft:organization:" + ORGANIZATION), eq(100), eq(Duration.ofHours(1))))
        .thenReturn(false);
    assertRefused(
        () -> service.draft(command("Porta B")), TooManyRequestsException.class, "RATE_LIMITED");

    assertThat(briefs).isEmpty();
  }

  @Test
  void refusesABlankOrTooLongBriefWithoutAskingTheAi() {
    assertRefused(
        () -> service.draft(command("  ")), RuleViolationException.class, "ALERT_MESSAGE_REQUIRED");
    assertRefused(
        () -> service.draft(command("a".repeat(501))),
        RuleViolationException.class,
        "ALERT_MESSAGE_TOO_LONG");
    assertThat(briefs).isEmpty();
  }

  @Test
  void refusesAnUnknownEventAnotherOrganizationAndAnEventThatIsOver() {
    assertRefused(
        () -> service.draft(new DraftAlertCommand(UUID.randomUUID(), MEMBER, "Porta B")),
        NotFoundException.class,
        "EVENT_NOT_FOUND");

    UUID outsider = UUID.randomUUID();
    when(users.findById(outsider))
        .thenReturn(
            Optional.of(User.restore(outsider, UUID.randomUUID(), Role.ORGANIZATION_MEMBER, true)));
    assertRefused(
        () -> service.draft(new DraftAlertCommand(event.getId(), outsider, "Porta B")),
        NotAllowedException.class,
        "NOT_EVENT_ORGANIZATION");

    event = StoredEvents.restore(event.getId(), ORGANIZATION, state(EventStatus.ENDED));
    assertRefused(() -> service.draft(command("Porta B")), ConflictException.class, "EVENT_CLOSED");

    assertThat(briefs).isEmpty();
  }

  private DraftAlertCommand command(String brief) {
    return new DraftAlertCommand(event.getId(), MEMBER, brief);
  }

  private long count(String outcome) {
    return meters.timer(AlertDraftService.TIMER, "outcome", outcome).count();
  }

  private static EventState state(EventStatus status) {
    return new EventState(
        status,
        new Schedule(NOW.minusSeconds(3600), null, NOW.plusSeconds(7200)),
        new Venue("Coliseu", "Porto", null));
  }

  private static void assertRefused(
      ThrowingCallable call, Class<? extends DomainException> type, String code) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(type, e -> assertThat(e.getCode()).isEqualTo(code));
  }
}
