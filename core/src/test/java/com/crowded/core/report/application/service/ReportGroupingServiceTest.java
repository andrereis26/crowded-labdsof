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
import com.crowded.core.event.domain.model.ReportCategory;
import com.crowded.core.event.domain.model.Schedule;
import com.crowded.core.event.domain.model.StoredEvents;
import com.crowded.core.event.domain.model.Venue;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.event.domain.repository.EventUpdates;
import com.crowded.core.event.domain.repository.ReportCategoryRepository;
import com.crowded.core.report.application.dto.ApplyGroupingCommand;
import com.crowded.core.report.application.dto.GroupedReports;
import com.crowded.core.report.domain.model.Confidence;
import com.crowded.core.report.domain.model.ConfidenceLevel;
import com.crowded.core.report.domain.model.GroupingMethod;
import com.crowded.core.report.domain.model.Incident;
import com.crowded.core.report.domain.model.IncidentStatus;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.model.ReportDetail;
import com.crowded.core.report.domain.repository.IncidentRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.NotFoundException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ReportGroupingServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-12T21:00:00Z");
  private static final UUID MEMBER = UUID.randomUUID();
  private static final Event EVENT =
      StoredEvents.restore(
          UUID.randomUUID(),
          UUID.randomUUID(),
          new EventState(
              EventStatus.ONGOING,
              new Schedule(NOW.minusSeconds(3600), null, NOW.plusSeconds(7200)),
              new Venue("Coliseu", "Porto", null)));

  private final EventRepository events = mock(EventRepository.class);
  private final EventAccess access = mock(EventAccess.class);
  private final IncidentRepository incidents = mock(IncidentRepository.class);
  private final ReportRepository reports = mock(ReportRepository.class);
  private final ReportCategoryRepository categories = mock(ReportCategoryRepository.class);
  private final EventUpdates updates = mock(EventUpdates.class);
  private final AuditLog audit = mock(AuditLog.class);
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final ReportGroupingService service =
      new ReportGroupingService(
          events,
          access,
          incidents,
          reports,
          categories,
          updates,
          audit,
          meters,
          Clock.fixed(NOW, ZoneOffset.UTC));

  @BeforeEach
  void knowTheCategories() {
    when(categories.findAll())
        .thenReturn(List.of(new ReportCategory("QUEUE_LENGTH", "Fila", false, true)));
  }

  @Test
  void opensAnIncidentWithTheAisSummary() {
    Report one = report(EVENT.getId(), null);
    Report two = report(EVENT.getId(), null);
    given(List.of(one, two), one, two);

    apply(GroupingMethod.AI_SIMILARITY, "Fila longa na Porta C", one, two);

    Incident opened = saved();
    assertThat(opened.getSummary()).isEqualTo("Fila longa na Porta C");
    assertThat(opened.getStatus()).isEqualTo(IncidentStatus.OPEN);
    assertThat(opened.getGroupingMethod()).isEqualTo(GroupingMethod.AI_SIMILARITY);
    assertThat(opened.getCreatedAt()).isEqualTo(NOW);
    assertThat(List.of(one, two)).allMatch(report -> opened.getId().equals(report.getIncidentId()));
    verify(reports).updateIncident(one);
    verify(reports).updateIncident(two);
    verify(updates).announce(EVENT.getId());
    assertGrouped("AI_SIMILARITY", "new", 2);
  }

  @Test
  void describesAnIncidentGroupedByRulesItself() {
    Report alone = report(EVENT.getId(), null);
    given(List.of(alone), alone);

    apply(GroupingMethod.CATEGORY_TIME_WINDOW, null, alone);

    assertThat(saved().getSummary()).isEqualTo("Fila: Porta C");
  }

  @Test
  void addsANewReportToTheIncidentOfTheOthersWithoutChangingItsStatus() {
    Incident incident = incident(IncidentStatus.ACKNOWLEDGED);
    Report grouped = report(EVENT.getId(), incident.getId());
    Report joining = report(EVENT.getId(), null);
    given(List.of(joining), grouped, joining);

    apply(GroupingMethod.CATEGORY_TIME_WINDOW, null, grouped, joining);

    assertThat(joining.getIncidentId()).isEqualTo(incident.getId());
    assertThat(saved()).isEqualTo(incident);
    assertThat(incident.getStatus()).isEqualTo(IncidentStatus.ACKNOWLEDGED);
    assertThat(incident.getSummary()).isEqualTo("Fila");
    verify(reports, never()).updateIncident(grouped);
    verify(updates).announce(EVENT.getId());
    assertGrouped("CATEGORY_TIME_WINDOW", "existing", 1);
  }

  @Test
  void opensANewIncidentWhenTheOthersWasResolvedMeanwhile() {
    Incident resolved = incident(IncidentStatus.RESOLVED);
    Report grouped = report(EVENT.getId(), resolved.getId());
    Report joining = report(EVENT.getId(), null);
    given(List.of(joining), grouped, joining);

    apply(GroupingMethod.CATEGORY_TIME_WINDOW, null, grouped, joining);

    assertThat(saved()).isNotEqualTo(resolved);
    assertThat(grouped.getIncidentId()).isEqualTo(resolved.getId());
  }

  @Test
  void changesNothingForAMessageAppliedBeforeOrReportsOfAnotherEvent() {
    Report grouped = report(EVENT.getId(), UUID.randomUUID());
    given(List.of(), grouped);
    apply(GroupingMethod.CATEGORY_TIME_WINDOW, null, grouped);

    Report elsewhere = report(UUID.randomUUID(), null);
    given(List.of(elsewhere), elsewhere);
    apply(GroupingMethod.CATEGORY_TIME_WINDOW, null, elsewhere);

    verify(incidents, never()).save(any());
    verify(reports, never()).updateIncident(any());
    verifyNoInteractions(updates);
    assertThat(elsewhere.getIncidentId()).isNull();
  }

  @Test
  void splitsReportsOutAndAuditsIt() {
    Incident incident = incident(IncidentStatus.OPEN);
    Report stays = report(EVENT.getId(), incident.getId());
    Report wrong = report(EVENT.getId(), incident.getId());
    when(events.findById(EVENT.getId())).thenReturn(Optional.of(EVENT));
    when(reports.findByIncidents(List.of(incident.getId()))).thenReturn(List.of(stays, wrong));

    UUID separate = service.split(MEMBER, incident.getId(), List.of(wrong.getId()));

    assertThat(saved().getId()).isEqualTo(separate);
    assertThat(wrong.getIncidentId()).isEqualTo(separate);
    verify(reports).updateIncident(wrong);
    verify(reports, never()).updateIncident(stays);
    verify(updates).announce(EVENT.getId());
    verify(audit)
        .record(
            MEMBER,
            EVENT.getId(),
            "INCIDENT_SPLIT",
            "Incident",
            incident.getId(),
            Map.of("newIncidentId", separate.toString(), "reports", 1));
    assertThat(
            meters
                .get("crowded.incidents.split")
                .tag("method", "CATEGORY_TIME_WINDOW")
                .counter()
                .count())
        .isOne();
  }

  @Test
  void refusesToSplitForAnotherOrganizationOrAnUnknownIncident() {
    Incident incident = incident(IncidentStatus.OPEN);
    List<UUID> some = List.of(UUID.randomUUID());
    assertThatThrownBy(() -> service.split(MEMBER, UUID.randomUUID(), some))
        .isInstanceOf(NotFoundException.class);
    when(events.findById(EVENT.getId())).thenReturn(Optional.of(EVENT));
    doThrow(new NotAllowedException("NOT_EVENT_ORGANIZATION", "Not yours."))
        .when(access)
        .checkManager(MEMBER, EVENT);

    assertThatThrownBy(() -> service.split(MEMBER, incident.getId(), some))
        .isInstanceOf(NotAllowedException.class);

    verifyNoInteractions(reports, updates, audit);
    verify(incidents, never()).save(any());
  }

  private void given(List<Report> ungrouped, Report... all) {
    when(reports.lockUngrouped(anyCollection())).thenReturn(ungrouped);
    when(reports.findAllById(anyCollection())).thenReturn(List.of(all));
  }

  private void apply(GroupingMethod method, String summary, Report... grouped) {
    List<UUID> ids = List.of(grouped).stream().map(Report::getId).toList();
    service.apply(
        new ApplyGroupingCommand(EVENT.getId(), method, List.of(new GroupedReports(ids, summary))));
  }

  private Incident saved() {
    ArgumentCaptor<Incident> saved = ArgumentCaptor.forClass(Incident.class);
    verify(incidents).save(saved.capture());
    return saved.getValue();
  }

  private void assertGrouped(String method, String incident, int count) {
    assertThat(
            meters
                .get("crowded.reports.grouped")
                .tags("method", method, "incident", incident)
                .counter()
                .count())
        .isEqualTo(count);
  }

  private Incident incident(IncidentStatus status) {
    Incident incident =
        Incident.restore(
            UUID.randomUUID(),
            EVENT.getId(),
            "Fila",
            status,
            GroupingMethod.CATEGORY_TIME_WINDOW,
            NOW.minusSeconds(600),
            null);
    when(incidents.findByIdForUpdate(incident.getId())).thenReturn(Optional.of(incident));
    return incident;
  }

  private static Report report(UUID event, UUID incident) {
    return Report.restore(
        UUID.randomUUID(),
        event,
        UUID.randomUUID(),
        "QUEUE_LENGTH",
        new ReportDetail(null, "Porta C", 20),
        null,
        NOW,
        true,
        new Confidence(0.5, ConfidenceLevel.MEDIUM, NOW),
        incident);
  }
}
