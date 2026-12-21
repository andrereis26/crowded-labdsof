package com.crowded.core.report.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.crowded.core.event.domain.model.ConfirmationRules;
import com.crowded.core.event.domain.model.ConfirmationSettings;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.event.domain.repository.EventUpdates;
import com.crowded.core.report.domain.model.Confidence;
import com.crowded.core.report.domain.model.ConfidenceLevel;
import com.crowded.core.report.domain.model.ConfidenceRules;
import com.crowded.core.report.domain.model.ConfirmationTally;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.model.ReportDetail;
import com.crowded.core.report.domain.repository.ConfirmationRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ConfidenceServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-12T20:00:00Z");

  private final ReportRepository reports = mock(ReportRepository.class);
  private final ConfirmationRepository confirmations = mock(ConfirmationRepository.class);
  private final EventRepository events = mock(EventRepository.class);
  private final EventUpdates updates = mock(EventUpdates.class);
  private final ConfidenceService service =
      new ConfidenceService(
          reports,
          confirmations,
          events,
          updates,
          ConfidenceRules.DEFAULT,
          Clock.fixed(NOW, ZoneOffset.UTC));

  private final Event event = mock(Event.class);
  private final UUID eventId = UUID.randomUUID();

  private Report report(ConfidenceLevel level, Instant reportedAt) {
    when(event.getId()).thenReturn(eventId);
    when(event.getConfirmations())
        .thenReturn(new ConfirmationSettings(Set.of("QUEUE_LENGTH"), ConfirmationRules.DEFAULT));
    when(events.findById(eventId)).thenReturn(Optional.of(event));
    return Report.restore(
        UUID.randomUUID(),
        eventId,
        UUID.randomUUID(),
        "QUEUE_LENGTH",
        new ReportDetail(null, "Porta C", 15),
        null,
        reportedAt,
        true,
        new Confidence(level == ConfidenceLevel.HIGH ? 1 : 0.5, level, reportedAt),
        null);
  }

  @Test
  void worksTheConfidenceOutAgainWhenAnAnswerArrivesAndAnnouncesThePage() {
    Report report = report(ConfidenceLevel.LOW, NOW.minusSeconds(300));
    when(confirmations.tally(report.getId())).thenReturn(new ConfirmationTally(6, 0, NOW));

    service.answered(report, event);

    assertThat(report.getConfidence().level()).isEqualTo(ConfidenceLevel.HIGH);
    verify(reports).updateConfidence(report);
    verify(updates).announce(eventId);
  }

  @Test
  void countsTheAnswersOnTheLockedReportSoAnswersThatArriveTogetherAreAllCounted() {
    Report answered = report(ConfidenceLevel.LOW, NOW.minusSeconds(300));
    Report locked = report(ConfidenceLevel.LOW, NOW.minusSeconds(300));
    when(reports.lockById(answered.getId())).thenReturn(Optional.of(locked));
    when(confirmations.tally(locked.getId())).thenReturn(new ConfirmationTally(6, 0, NOW));

    service.answered(answered, event);

    assertThat(locked.getConfidence().level()).isEqualTo(ConfidenceLevel.HIGH);
    verify(reports).updateConfidence(locked);
  }

  @Test
  void lowersTheLevelOfReportsAsTimePassesAndAnnouncesOnlyThePagesThatChanged() {
    Report faded = report(ConfidenceLevel.HIGH, NOW.minusSeconds(3600));
    when(confirmations.tally(faded.getId()))
        .thenReturn(new ConfirmationTally(8, 0, NOW.minusSeconds(3000)));
    when(reports.lockConfident()).thenReturn(List.of(faded));

    assertThat(service.decay()).isEqualTo(1);

    assertThat(faded.getConfidence().level()).isEqualTo(ConfidenceLevel.LOW);
    verify(updates).announce(eventId);
  }

  @Test
  void announcesNothingWhenNoLevelFell() {
    Report fresh = report(ConfidenceLevel.HIGH, NOW.minusSeconds(60));
    when(confirmations.tally(fresh.getId()))
        .thenReturn(new ConfirmationTally(8, 0, NOW.minusSeconds(30)));
    when(reports.lockConfident()).thenReturn(List.of(fresh));

    assertThat(service.decay()).isZero();

    verify(updates, never()).announce(eventId);
  }
}
