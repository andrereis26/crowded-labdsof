package com.crowded.core.report.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.crowded.core.connection.domain.repository.ConnectionRepository;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.report.application.dto.AnswerConfirmationCommand;
import com.crowded.core.report.domain.model.ConfirmationAnswer;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.repository.ConfirmationPromptRepository;
import com.crowded.core.report.domain.repository.ConfirmationRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import com.crowded.core.shared.domain.exception.DomainException;
import com.crowded.core.shared.domain.repository.RateLimiter;
import com.crowded.core.user.domain.model.Role;
import com.crowded.core.user.domain.model.User;
import com.crowded.core.user.domain.repository.UserRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ConfirmationServiceTest {

  private final ReportRepository reports = mock(ReportRepository.class);
  private final EventRepository events = mock(EventRepository.class);
  private final UserRepository users = mock(UserRepository.class);
  private final ConnectionRepository connections = mock(ConnectionRepository.class);
  private final ConfirmationRepository confirmations = mock(ConfirmationRepository.class);
  private final ConfirmationPromptRepository prompts = mock(ConfirmationPromptRepository.class);
  private final ConfidenceService confidence = mock(ConfidenceService.class);
  private final RateLimiter limiter = mock(RateLimiter.class);
  private final ConfirmationService service =
      new ConfirmationService(
          reports,
          events,
          users,
          connections,
          confirmations,
          prompts,
          confidence,
          limiter,
          30,
          Clock.systemUTC(),
          new SimpleMeterRegistry());

  private final UUID userId = UUID.randomUUID();
  private final Report report = mock(Report.class);
  private final Event event = mock(Event.class);

  @BeforeEach
  void aReportAtAnEvent() {
    UUID reportId = UUID.randomUUID();
    UUID eventId = UUID.randomUUID();
    when(report.getId()).thenReturn(reportId);
    when(report.getEventId()).thenReturn(eventId);
    when(event.getId()).thenReturn(eventId);
    when(reports.findById(reportId)).thenReturn(Optional.of(report));
    when(events.findById(eventId)).thenReturn(Optional.of(event));
    when(users.findById(userId))
        .thenReturn(Optional.of(User.restore(userId, null, Role.PARTICIPANT, true)));
  }

  @Test
  void refusesWhoIsNotConnectedToTheEvent() {
    refused(() -> service.answer(command()), "NOT_CONNECTED");
    verify(confirmations, never()).add(any());
  }

  @Test
  void refusesAnswersAboveTheHourlyLimit() {
    when(connections.isConnected(userId, event.getId())).thenReturn(true);
    when(limiter.tryAcquire(anyString(), anyInt(), any())).thenReturn(false);

    refused(() -> service.answer(command()), "RATE_LIMITED");
    verify(confirmations, never()).add(any());
  }

  @Test
  void showsAPromptOnlyToWhoWasAsked() {
    refused(() -> service.prompt(userId, report.getId()), "REPORT_NOT_FOUND");
    when(prompts.wasAsked(report.getId(), userId)).thenReturn(true);
    when(reports.findById(report.getId())).thenReturn(Optional.empty());
    refused(() -> service.prompt(userId, report.getId()), "REPORT_NOT_FOUND");
  }

  private AnswerConfirmationCommand command() {
    return new AnswerConfirmationCommand(
        report.getId(), userId, ConfirmationAnswer.YES, 41.17, -8.68);
  }

  private static void refused(Runnable action, String code) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            DomainException.class, e -> assertThat(e.getCode()).isEqualTo(code));
  }
}
