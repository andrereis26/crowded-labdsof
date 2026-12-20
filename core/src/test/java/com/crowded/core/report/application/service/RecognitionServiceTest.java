package com.crowded.core.report.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.crowded.core.audit.application.service.AuditLog;
import com.crowded.core.event.application.service.EventAccess;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.model.EventState;
import com.crowded.core.event.domain.model.EventStatus;
import com.crowded.core.event.domain.model.Schedule;
import com.crowded.core.event.domain.model.StoredEvents;
import com.crowded.core.event.domain.model.Venue;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.outbox.application.service.NotificationRequester;
import com.crowded.core.report.application.dto.RecognitionResult;
import com.crowded.core.report.domain.model.Confidence;
import com.crowded.core.report.domain.model.ConfidenceLevel;
import com.crowded.core.report.domain.model.GroupingMethod;
import com.crowded.core.report.domain.model.Incident;
import com.crowded.core.report.domain.model.IncidentStatus;
import com.crowded.core.report.domain.model.Recognition;
import com.crowded.core.report.domain.model.RecognitionImpact;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.model.ReportDetail;
import com.crowded.core.report.domain.repository.IncidentRepository;
import com.crowded.core.report.domain.repository.RecognitionRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.DomainException;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.NotFoundException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RecognitionServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-12T21:00:00Z");
  private static final UUID ORGANIZATION = UUID.randomUUID();
  private static final UUID MEMBER = UUID.randomUUID();
  private static final UUID REPORTER = UUID.randomUUID();
  private static final Event EVENT =
      StoredEvents.restore(
          UUID.randomUUID(),
          ORGANIZATION,
          new EventState(
              EventStatus.ONGOING,
              new Schedule(NOW.minusSeconds(3600), null, NOW.plusSeconds(7200)),
              new Venue("Coliseu", "Porto", null)));

  private final ReportRepository reports = mock(ReportRepository.class);
  private final EventRepository events = mock(EventRepository.class);
  private final EventAccess access = mock(EventAccess.class);
  private final IncidentRepository incidents = mock(IncidentRepository.class);
  private final RecognitionRepository recognitions = mock(RecognitionRepository.class);
  private final NotificationRequester notifications = mock(NotificationRequester.class);
  private final AuditLog audit = mock(AuditLog.class);
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final RecognitionService service =
      new RecognitionService(
          reports,
          events,
          access,
          incidents,
          recognitions,
          notifications,
          audit,
          meters,
          Clock.fixed(NOW, ZoneOffset.UTC));

  private final Incident incident =
      Incident.restore(
          UUID.randomUUID(),
          EVENT.getId(),
          "Fila longa na Porta C",
          IncidentStatus.ACKNOWLEDGED,
          GroupingMethod.AI_SIMILARITY,
          NOW.minusSeconds(600),
          null);
  private final Report report = report(incident.getId());

  @Test
  void marksAReportHelpfulAuditsItAndNotifiesOnlyItsReporter() {
    givenReport(report);
    when(incidents.findById(incident.getId())).thenReturn(Optional.of(incident));
    when(incidents.usersReachedByAlerts(incident.getId())).thenReturn(OptionalInt.of(1240));

    RecognitionResult result = service.markHelpful(MEMBER, report.getId());

    assertThat(result.impact()).isEqualTo(RecognitionImpact.ALERT_SENT);
    assertThat(result.reachedUsers()).isEqualTo(1240);
    ArgumentCaptor<Recognition> saved = ArgumentCaptor.forClass(Recognition.class);
    verify(recognitions).add(saved.capture());
    assertThat(saved.getValue().getId()).isEqualTo(result.recognitionId());
    assertThat(saved.getValue().getReportId()).isEqualTo(report.getId());
    assertThat(saved.getValue().getGrantedAt()).isEqualTo(NOW);
    verify(notifications)
        .requestFor("RECOGNITION", EVENT.getId(), result.recognitionId(), List.of(REPORTER));
    verify(audit)
        .record(
            MEMBER,
            EVENT.getId(),
            "REPORT_MARKED_HELPFUL",
            "Recognition",
            result.recognitionId(),
            Map.of(
                "reportId",
                report.getId().toString(),
                "impact",
                "ALERT_SENT",
                "reachedUsers",
                1240));
    assertThat(
            meters.get("crowded.reports.recognized").tag("impact", "ALERT_SENT").counter().count())
        .isOne();
  }

  @Test
  void aReportInNoIncidentIsJustHelpful() {
    Report alone = report(null);
    givenReport(alone);

    RecognitionResult result = service.markHelpful(MEMBER, alone.getId());

    assertThat(result.impact()).isEqualTo(RecognitionImpact.HELPFUL);
    assertThat(result.reachedUsers()).isNull();
    verifyNoInteractions(incidents);
  }

  @Test
  void refusesAMemberOfAnotherOrganizationAndChangesNothing() {
    givenReport(report);
    doThrow(new NotAllowedException("NOT_EVENT_ORGANIZATION", "Not yours."))
        .when(access)
        .checkManager(MEMBER, EVENT);

    assertRefused(
        () -> service.markHelpful(MEMBER, report.getId()),
        NotAllowedException.class,
        "NOT_EVENT_ORGANIZATION");
    assertNothingChanged();
  }

  @Test
  void refusesAReportAlreadyMarkedHelpful() {
    givenReport(report);
    when(incidents.findById(incident.getId())).thenReturn(Optional.of(incident));
    when(incidents.usersReachedByAlerts(incident.getId())).thenReturn(OptionalInt.empty());
    when(recognitions.existsForReport(report.getId())).thenReturn(true);

    assertRefused(
        () -> service.markHelpful(MEMBER, report.getId()),
        ConflictException.class,
        "ALREADY_RECOGNIZED");
    assertNothingChanged();
  }

  @Test
  void refusesAReportThatDoesNotExist() {
    assertRefused(
        () -> service.markHelpful(MEMBER, report.getId()),
        NotFoundException.class,
        "REPORT_NOT_FOUND");
    when(reports.findById(report.getId())).thenReturn(Optional.of(report));
    assertRefused(
        () -> service.markHelpful(MEMBER, report.getId()),
        NotFoundException.class,
        "REPORT_NOT_FOUND");
    when(events.findById(EVENT.getId())).thenReturn(Optional.of(EVENT));
    assertRefused(
        () -> service.markHelpful(MEMBER, report.getId()),
        NotFoundException.class,
        "INCIDENT_NOT_FOUND");
    assertNothingChanged();
  }

  private void givenReport(Report found) {
    when(reports.findById(found.getId())).thenReturn(Optional.of(found));
    when(events.findById(EVENT.getId())).thenReturn(Optional.of(EVENT));
  }

  private void assertNothingChanged() {
    verify(recognitions, never()).add(any());
    verify(notifications, never()).requestFor(any(), any(), any(), anyCollection());
    verifyNoInteractions(audit);
  }

  private static void assertRefused(
      ThrowingCallable call, Class<? extends DomainException> type, String code) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(type, e -> assertThat(e.getCode()).isEqualTo(code));
  }

  private static Report report(UUID incidentId) {
    return Report.restore(
        UUID.randomUUID(),
        EVENT.getId(),
        REPORTER,
        "ON_SITE_PROBLEM",
        new ReportDetail(null, null, null),
        null,
        NOW.minusSeconds(900),
        true,
        new Confidence(0, ConfidenceLevel.LOW, NOW),
        incidentId);
  }
}
