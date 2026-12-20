package com.crowded.core.report.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.crowded.core.connection.domain.repository.ConnectionRepository;
import com.crowded.core.event.domain.model.ConfirmationRules;
import com.crowded.core.event.domain.model.ConfirmationSettings;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.outbox.application.service.NotificationRequester;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.repository.ConfirmationPromptRepository;
import com.crowded.core.report.domain.repository.ConfirmationRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ConfirmationSamplerTest {

  private static final Instant NOW = Instant.parse("2026-12-20T21:00:00Z");

  private final ReportRepository reports = mock(ReportRepository.class);
  private final EventRepository events = mock(EventRepository.class);
  private final ConfirmationRepository confirmations = mock(ConfirmationRepository.class);
  private final ConfirmationPromptRepository prompts = mock(ConfirmationPromptRepository.class);
  private final ConnectionRepository connections = mock(ConnectionRepository.class);
  private final NotificationRequester notifier = mock(NotificationRequester.class);
  private final ConfirmationSampler sampler =
      new ConfirmationSampler(
          reports,
          events,
          confirmations,
          prompts,
          connections,
          notifier,
          Clock.fixed(NOW, ZoneOffset.UTC),
          new SimpleMeterRegistry());

  private final Report report = mock(Report.class);
  private final Event event = mock(Event.class);

  @Test
  void asksNobodyWhenTheReportNeedsNoMoreAnswers() {
    when(report.promptsNeeded(event, 0, NOW)).thenReturn(0);

    assertThat(sampler.sample(report, event, NOW)).isZero();
    verifyNoInteractions(prompts, connections, notifier);
  }

  @Test
  void asksNobodyWhenNoParticipantMayBeAsked() {
    when(report.promptsNeeded(event, 0, NOW)).thenReturn(16);
    when(event.getConfirmations())
        .thenReturn(new ConfirmationSettings(Set.of("QUEUE_LENGTH"), ConfirmationRules.DEFAULT));
    when(prompts.pickCandidates(any(), any(), any(), any(), anyInt())).thenReturn(List.of());

    assertThat(sampler.sample(report, event, NOW)).isZero();
    verify(prompts, never()).addAll(any(), anyList(), any());
    verifyNoInteractions(notifier);
  }

  @Test
  void skipsTheReportsOfAnEventThatIsGone() {
    UUID eventId = UUID.randomUUID();
    when(report.getEventId()).thenReturn(eventId);
    when(reports.lockReportedSince(NOW.minus(Report.PROMPT_WINDOW))).thenReturn(List.of(report));
    when(events.findById(eventId)).thenReturn(Optional.empty());

    assertThat(sampler.topUp()).isZero();
    verifyNoInteractions(prompts, notifier);
  }
}
