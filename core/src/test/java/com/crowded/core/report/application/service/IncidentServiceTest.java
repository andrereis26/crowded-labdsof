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
import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.model.EventState;
import com.crowded.core.event.domain.model.EventStatus;
import com.crowded.core.event.domain.model.Schedule;
import com.crowded.core.event.domain.model.StoredEvents;
import com.crowded.core.event.domain.model.Venue;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.event.domain.repository.EventUpdates;
import com.crowded.core.outbox.application.service.NotificationRequester;
import com.crowded.core.report.application.dto.IncidentOverview;
import com.crowded.core.report.application.dto.IncidentReport;
import com.crowded.core.report.domain.model.Confidence;
import com.crowded.core.report.domain.model.ConfidenceLevel;
import com.crowded.core.report.domain.model.GroupingMethod;
import com.crowded.core.report.domain.model.Incident;
import com.crowded.core.report.domain.model.IncidentStatus;
import com.crowded.core.report.domain.model.Recognition;
import com.crowded.core.report.domain.model.RecognitionImpact;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.model.ReportDescription;
import com.crowded.core.report.domain.model.ReportDetail;
import com.crowded.core.report.domain.repository.IncidentRepository;
import com.crowded.core.report.domain.repository.RecognitionRepository;
import com.crowded.core.report.domain.repository.ReportPhotoRepository;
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
import java.util.Set;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class IncidentServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-12T21:00:00Z");
  private static final UUID ORGANIZATION = UUID.randomUUID();
  private static final UUID MEMBER = UUID.randomUUID();
  private static final UUID REPORTER = UUID.randomUUID();
  private static final UUID OTHER_REPORTER = UUID.randomUUID();
  private static final Event EVENT =
      StoredEvents.restore(
          UUID.randomUUID(),
          ORGANIZATION,
          new EventState(
              EventStatus.ONGOING,
              new Schedule(NOW.minusSeconds(3600), null, NOW.plusSeconds(7200)),
              new Venue("Coliseu", "Porto", null)));

  private final EventRepository events = mock(EventRepository.class);
  private final EventAccess access = mock(EventAccess.class);
  private final IncidentRepository incidents = mock(IncidentRepository.class);
  private final ReportRepository reports = mock(ReportRepository.class);
  private final ReportPhotoRepository photos = mock(ReportPhotoRepository.class);
  private final RecognitionRepository recognitions = mock(RecognitionRepository.class);
  private final NotificationRequester notifications = mock(NotificationRequester.class);
  private final EventUpdates updates = mock(EventUpdates.class);
  private final AuditLog audit = mock(AuditLog.class);
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final IncidentService service =
      new IncidentService(
          events,
          access,
          incidents,
          reports,
          photos,
          recognitions,
          notifications,
          updates,
          audit,
          meters,
          Clock.fixed(NOW, ZoneOffset.UTC));

  private final Incident open = incident(IncidentStatus.OPEN);
  private final Incident resolved = incident(IncidentStatus.RESOLVED);
  private final Report crowd =
      report(open, REPORTER, "CROWD_LEVEL", new ReportDetail(CrowdLevel.FULL, null, null), "Cheio");
  private final Report queue =
      report(open, OTHER_REPORTER, "QUEUE_LENGTH", new ReportDetail(null, "Porta C", 20), null);
  private final Report again =
      report(open, REPORTER, "CROWD_LEVEL", new ReportDetail(CrowdLevel.HIGH, null, null), null);

  @Test
  void listsTheIncidentsWithTheirReportsWithoutTheReporters() {
    givenMember(ORGANIZATION);
    when(events.findById(EVENT.getId())).thenReturn(Optional.of(EVENT));
    when(incidents.findByEvent(EVENT.getId())).thenReturn(List.of(open, resolved));
    when(reports.findByIncidents(List.of(open.getId(), resolved.getId())))
        .thenReturn(List.of(crowd, queue));
    when(photos.findReportsWithPhoto(List.of(crowd.getId(), queue.getId())))
        .thenReturn(Set.of(queue.getId()));
    when(recognitions.findByReports(List.of(crowd.getId(), queue.getId())))
        .thenReturn(
            List.of(
                Recognition.restore(
                    UUID.randomUUID(), crowd.getId(), RecognitionImpact.HELPFUL, null, NOW)));

    List<IncidentOverview> found = service.list(MEMBER, EVENT.getId(), null);

    assertThat(found)
        .extracting(IncidentOverview::id)
        .containsExactly(open.getId(), resolved.getId());
    assertThat(found.get(0).summary()).isEqualTo("Fila longa na Porta C");
    assertThat(found.get(0).groupingMethod()).isEqualTo(GroupingMethod.AI_SIMILARITY);
    assertThat(found.get(0).reports())
        .containsExactly(
            new IncidentReport(
                crowd.getId(),
                "CROWD_LEVEL",
                "Cheio",
                CrowdLevel.FULL,
                null,
                null,
                NOW,
                ConfidenceLevel.HIGH,
                false,
                true),
            // Queues are not confirmed at this event, so they show no confidence.
            new IncidentReport(
                queue.getId(), "QUEUE_LENGTH", null, null, "Porta C", 20, NOW, null, true, false));
    assertThat(found.get(1).reports()).isEmpty();
  }

  @Test
  void listsOnlyTheIncidentsInTheStatusAsked() {
    givenMember(ORGANIZATION);
    when(events.findById(EVENT.getId())).thenReturn(Optional.of(EVENT));
    when(incidents.findByEvent(EVENT.getId())).thenReturn(List.of(open, resolved));

    assertThat(service.list(MEMBER, EVENT.getId(), IncidentStatus.RESOLVED))
        .extracting(IncidentOverview::id)
        .containsExactly(resolved.getId());
  }

  @Test
  void showsTheIncidentsOnlyToTheEventsOrganization() {
    givenMember(UUID.randomUUID());
    when(events.findById(EVENT.getId())).thenReturn(Optional.of(EVENT));

    assertRefused(
        () -> service.list(MEMBER, EVENT.getId(), null),
        NotAllowedException.class,
        "NOT_EVENT_ORGANIZATION");
    verifyNoInteractions(incidents);
    assertRefused(
        () -> service.list(MEMBER, UUID.randomUUID(), null),
        NotFoundException.class,
        "EVENT_NOT_FOUND");
  }

  @Test
  void acknowledgesAnIncidentAuditsItAndNotifiesEachReporterOnce() {
    givenIncident(open, ORGANIZATION);
    when(reports.findByIncidents(List.of(open.getId()))).thenReturn(List.of(crowd, queue, again));

    IncidentStatus status = service.changeStatus(MEMBER, open.getId(), IncidentStatus.ACKNOWLEDGED);

    assertThat(status).isEqualTo(IncidentStatus.ACKNOWLEDGED);
    verify(incidents).save(open);
    verify(updates).announce(EVENT.getId());
    verify(notifications)
        .requestFor(
            "INCIDENT_STATUS", EVENT.getId(), open.getId(), List.of(REPORTER, OTHER_REPORTER));
    verify(audit)
        .record(
            MEMBER,
            EVENT.getId(),
            "INCIDENT_ACKNOWLEDGED",
            "Incident",
            open.getId(),
            Map.of("previousStatus", "OPEN", "reporters", 2));
    assertThat(
            meters
                .get("crowded.incidents.status-changed")
                .tag("status", "ACKNOWLEDGED")
                .counter()
                .count())
        .isOne();
  }

  @Test
  void resolvingAnIncidentKeepsWhenItWasResolved() {
    givenIncident(open, ORGANIZATION);
    when(reports.findByIncidents(List.of(open.getId()))).thenReturn(List.of(crowd));

    service.changeStatus(MEMBER, open.getId(), IncidentStatus.RESOLVED);

    assertThat(open.getResolvedAt()).isEqualTo(NOW);
  }

  @Test
  void refusesAMemberOfAnotherOrganizationAndChangesNothing() {
    givenIncident(open, UUID.randomUUID());

    assertRefused(
        () -> service.changeStatus(MEMBER, open.getId(), IncidentStatus.RESOLVED),
        NotAllowedException.class,
        "NOT_EVENT_ORGANIZATION");
    assertThat(open.getStatus()).isEqualTo(IncidentStatus.OPEN);
    assertNothingChanged();
  }

  @Test
  void refusesAChangeTheIncidentCannotTakeAndNotifiesNobody() {
    givenIncident(resolved, ORGANIZATION);

    assertRefused(
        () -> service.changeStatus(MEMBER, resolved.getId(), IncidentStatus.RESOLVED),
        ConflictException.class,
        "INCIDENT_ALREADY_RESOLVED");
    assertNothingChanged();
  }

  @Test
  void refusesAnIncidentThatDoesNotExist() {
    assertRefused(
        () -> service.changeStatus(MEMBER, UUID.randomUUID(), IncidentStatus.RESOLVED),
        NotFoundException.class,
        "INCIDENT_NOT_FOUND");
    when(incidents.findByIdForUpdate(open.getId())).thenReturn(Optional.of(open));
    assertRefused(
        () -> service.changeStatus(MEMBER, open.getId(), IncidentStatus.RESOLVED),
        NotFoundException.class,
        "INCIDENT_NOT_FOUND");
    assertNothingChanged();
  }

  private void givenIncident(Incident incident, UUID memberOrganization) {
    when(incidents.findByIdForUpdate(incident.getId())).thenReturn(Optional.of(incident));
    when(events.findById(EVENT.getId())).thenReturn(Optional.of(EVENT));
    givenMember(memberOrganization);
  }

  /** The member belongs to the event's organization unless {@code organization} is another. */
  private void givenMember(UUID organization) {
    if (!organization.equals(ORGANIZATION)) {
      doThrow(new NotAllowedException("NOT_EVENT_ORGANIZATION", "Not yours."))
          .when(access)
          .checkManager(MEMBER, EVENT);
    }
  }

  private void assertNothingChanged() {
    verify(incidents, never()).save(any());
    verify(notifications, never()).requestFor(any(), any(), any(), anyCollection());
    verifyNoInteractions(audit);
  }

  private static void assertRefused(
      ThrowingCallable call, Class<? extends DomainException> type, String code) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(type, e -> assertThat(e.getCode()).isEqualTo(code));
  }

  private static Incident incident(IncidentStatus status) {
    return Incident.restore(
        UUID.randomUUID(),
        EVENT.getId(),
        "Fila longa na Porta C",
        status,
        GroupingMethod.AI_SIMILARITY,
        NOW.minusSeconds(600),
        null);
  }

  private static Report report(
      Incident incident, UUID reporter, String category, ReportDetail detail, String text) {
    return Report.restore(
        UUID.randomUUID(),
        EVENT.getId(),
        reporter,
        category,
        detail,
        ReportDescription.ofNullable(text),
        NOW,
        true,
        new Confidence(0.9, ConfidenceLevel.HIGH, NOW),
        incident.getId());
  }
}
