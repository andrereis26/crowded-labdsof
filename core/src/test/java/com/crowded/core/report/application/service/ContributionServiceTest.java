package com.crowded.core.report.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.model.EventState;
import com.crowded.core.event.domain.model.EventStatus;
import com.crowded.core.event.domain.model.Schedule;
import com.crowded.core.event.domain.model.StoredEvents;
import com.crowded.core.event.domain.model.Venue;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.report.application.dto.Contribution;
import com.crowded.core.report.application.dto.ContributionRecognition;
import com.crowded.core.report.application.dto.ContributionType;
import com.crowded.core.report.domain.model.Confidence;
import com.crowded.core.report.domain.model.ConfidenceLevel;
import com.crowded.core.report.domain.model.Confirmation;
import com.crowded.core.report.domain.model.ConfirmationAnswer;
import com.crowded.core.report.domain.model.GroupingMethod;
import com.crowded.core.report.domain.model.Incident;
import com.crowded.core.report.domain.model.IncidentStatus;
import com.crowded.core.report.domain.model.Recognition;
import com.crowded.core.report.domain.model.RecognitionImpact;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.model.ReportDescription;
import com.crowded.core.report.domain.model.ReportDetail;
import com.crowded.core.report.domain.repository.ConfirmationRepository;
import com.crowded.core.report.domain.repository.IncidentRepository;
import com.crowded.core.report.domain.repository.RecognitionRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ContributionServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-12T21:00:00Z");
  private static final UUID USER = UUID.randomUUID();
  private static final UUID SOMEONE = UUID.randomUUID();
  private static final Event EVENT =
      StoredEvents.restore(
          UUID.randomUUID(),
          UUID.randomUUID(),
          new EventState(
              EventStatus.ONGOING,
              new Schedule(NOW.minusSeconds(3600), null, NOW.plusSeconds(7200)),
              new Venue("Coliseu", "Porto", null)));

  private final ReportRepository reports = mock(ReportRepository.class);
  private final ConfirmationRepository confirmations = mock(ConfirmationRepository.class);
  private final RecognitionRepository recognitions = mock(RecognitionRepository.class);
  private final IncidentRepository incidents = mock(IncidentRepository.class);
  private final EventRepository events = mock(EventRepository.class);
  private final ContributionService service =
      new ContributionService(reports, confirmations, recognitions, incidents, events);

  @Test
  void listsTheParticipantsReportsAndAnswersWithWhatCameOfThem() {
    Incident resolved =
        Incident.restore(
            UUID.randomUUID(),
            EVENT.getId(),
            "Falta de água",
            IncidentStatus.RESOLVED,
            GroupingMethod.AI_SIMILARITY,
            NOW.minusSeconds(3000),
            NOW.minusSeconds(1920));
    Report helped = report(USER, resolved, "Falta de água no bar", ConfidenceLevel.LOW, 3000);
    Report pending = report(USER, null, null, ConfidenceLevel.LOW, 600);
    Report others = report(SOMEONE, null, "Rampa bloqueada", ConfidenceLevel.HIGH, 2400);
    Confirmation answer =
        Confirmation.restore(
            UUID.randomUUID(),
            others.getId(),
            USER,
            ConfirmationAnswer.YES,
            NOW.minusSeconds(1800),
            true);
    Recognition recognition =
        Recognition.restore(
            UUID.randomUUID(), helped.getId(), RecognitionImpact.INCIDENT_RESOLVED, 1240, NOW);
    when(reports.findByReporter(USER)).thenReturn(List.of(pending, helped));
    when(confirmations.findByUser(USER)).thenReturn(List.of(answer));
    when(reports.findAllById(List.of(others.getId()))).thenReturn(List.of(others));
    when(events.findAllById(List.of(EVENT.getId()))).thenReturn(List.of(EVENT));
    when(incidents.findAllById(List.of(resolved.getId()))).thenReturn(List.of(resolved));
    when(confirmations.countYesByReports(Set.of(pending.getId(), helped.getId(), others.getId())))
        .thenReturn(Map.of(helped.getId(), 6, others.getId(), 4));
    when(recognitions.findByReports(Set.of(pending.getId(), helped.getId())))
        .thenReturn(List.of(recognition));

    List<Contribution> history = service.list(USER);

    assertThat(history)
        .containsExactly(
            new Contribution(
                ContributionType.REPORT,
                pending.getId(),
                pending.getId(),
                EVENT.getId(),
                "Concerto",
                "CROWD_LEVEL",
                null,
                NOW.minusSeconds(600),
                null,
                0,
                false,
                null,
                null),
            // Someone else's words are never shown, only the participant's answer.
            new Contribution(
                ContributionType.CONFIRMATION,
                answer.getId(),
                others.getId(),
                EVENT.getId(),
                "Concerto",
                "CROWD_LEVEL",
                null,
                NOW.minusSeconds(1800),
                ConfirmationAnswer.YES,
                4,
                true,
                null,
                null),
            new Contribution(
                ContributionType.REPORT,
                helped.getId(),
                helped.getId(),
                EVENT.getId(),
                "Concerto",
                "CROWD_LEVEL",
                "Falta de água no bar",
                NOW.minusSeconds(3000),
                null,
                6,
                false,
                IncidentStatus.RESOLVED,
                new ContributionRecognition(
                    recognition.getId(), RecognitionImpact.INCIDENT_RESOLVED, 1240, NOW, 18L)));
  }

  @Test
  void isEmptyForSomeoneWhoNeverContributed() {
    assertThat(service.list(USER)).isEmpty();
  }

  private static Report report(
      UUID reporter, Incident incident, String text, ConfidenceLevel level, long secondsAgo) {
    return Report.restore(
        UUID.randomUUID(),
        EVENT.getId(),
        reporter,
        "CROWD_LEVEL",
        new ReportDetail(CrowdLevel.HIGH, null, null),
        ReportDescription.ofNullable(text),
        NOW.minusSeconds(secondsAgo),
        true,
        new Confidence(level == ConfidenceLevel.HIGH ? 0.9 : 0, level, NOW),
        incident == null ? null : incident.getId());
  }
}
