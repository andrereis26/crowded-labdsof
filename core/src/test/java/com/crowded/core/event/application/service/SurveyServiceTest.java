package com.crowded.core.event.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.crowded.core.audit.application.service.AuditLog;
import com.crowded.core.connection.domain.repository.ConnectionRepository;
import com.crowded.core.event.application.dto.AnswerSurveyCommand;
import com.crowded.core.event.application.dto.PublishSurveyCommand;
import com.crowded.core.event.application.dto.SurveyView;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.model.EventState;
import com.crowded.core.event.domain.model.EventStatus;
import com.crowded.core.event.domain.model.EventSurvey;
import com.crowded.core.event.domain.model.Schedule;
import com.crowded.core.event.domain.model.StoredEvents;
import com.crowded.core.event.domain.model.SurveyResponse;
import com.crowded.core.event.domain.model.SurveyType;
import com.crowded.core.event.domain.model.Venue;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.event.domain.repository.EventSurveyRepository;
import com.crowded.core.event.domain.repository.SurveyResponseRepository;
import com.crowded.core.outbox.application.service.NotificationRequester;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.NotFoundException;
import com.crowded.core.user.domain.model.Role;
import com.crowded.core.user.domain.model.User;
import com.crowded.core.user.domain.repository.UserRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SurveyServiceTest {

  private static final Instant NOW = Instant.parse("2026-11-20T21:00:00Z");
  private static final UUID ORGANIZATION = UUID.randomUUID();
  private static final UUID MEMBER = UUID.randomUUID();
  private static final UUID PARTICIPANT = UUID.randomUUID();

  private final EventRepository events = mock(EventRepository.class);
  private final EventSurveyRepository surveys = mock(EventSurveyRepository.class);
  private final SurveyResponseRepository responses = mock(SurveyResponseRepository.class);
  private final UserRepository users = mock(UserRepository.class);
  private final ConnectionRepository connections = mock(ConnectionRepository.class);
  private final NotificationRequester notifications = mock(NotificationRequester.class);
  private final AuditLog audit = mock(AuditLog.class);
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final SurveyService service =
      new SurveyService(
          events,
          surveys,
          responses,
          new EventAccess(events, users, connections, meters),
          users,
          notifications,
          audit,
          Clock.fixed(NOW, ZoneOffset.UTC),
          meters);

  private final Event event =
      StoredEvents.restore(
          UUID.randomUUID(),
          ORGANIZATION,
          new EventState(
              EventStatus.ONGOING,
              new Schedule(NOW.minusSeconds(3600), null, NOW.plusSeconds(7200)),
              new Venue("Coliseu", "Porto", null)));

  @Test
  void publishesAnUrgentSurveyAuditsItAndAsksToNotifyTheParticipants() {
    givenEventAndUsers();

    SurveyView view =
        service.publish(
            new PublishSurveyCommand(
                event.getId(),
                MEMBER,
                SurveyType.CONFIRMATION,
                "A Porta B continua fechada?",
                List.of("Sim", "Não"),
                true,
                NOW.plusSeconds(1800)));

    assertThat(view.text()).isEqualTo("A Porta B continua fechada?");
    assertThat(view.options()).containsExactly("Sim", "Não");
    assertThat(view.urgent()).isTrue();
    assertThat(view.open()).isTrue();
    assertThat(view.myAnswer()).isNull();
    assertThat(view.results().responses()).isZero();
    assertThat(view.results().counts()).containsExactly(0, 0);
    verify(surveys).save(any(EventSurvey.class));
    verify(notifications).request("ORGANIZATION_SURVEY", event.getId(), view.id());
    verify(audit)
        .record(
            MEMBER,
            event.getId(),
            "SURVEY_PUBLISHED",
            "EventSurvey",
            view.id(),
            Map.of("type", "CONFIRMATION", "urgent", true));
    assertThat(
            meters
                .get("crowded.surveys.published")
                .tag("type", "CONFIRMATION")
                .tag("urgent", "true")
                .counter()
                .count())
        .isOne();
  }

  @Test
  void publishesANonUrgentSurveyWithoutNotifying() {
    givenEventAndUsers();

    service.publish(
        new PublishSurveyCommand(
            event.getId(), MEMBER, SurveyType.IDEA, "Ideias?", List.of(), false, null));

    verify(surveys).save(any(EventSurvey.class));
    verifyNoInteractions(notifications);
  }

  @Test
  void refusesAnotherOrganizationAndAMissingEvent() {
    givenEventAndUsers();
    UUID outsider = UUID.randomUUID();
    when(users.findById(outsider))
        .thenReturn(
            Optional.of(User.restore(outsider, UUID.randomUUID(), Role.ORGANIZATION_MEMBER, true)));

    assertThatThrownBy(
            () ->
                service.publish(
                    new PublishSurveyCommand(
                        event.getId(), outsider, SurveyType.IDEA, "Ideias?", null, false, null)))
        .isInstanceOf(NotAllowedException.class);
    assertThatThrownBy(
            () ->
                service.publish(
                    new PublishSurveyCommand(
                        UUID.randomUUID(), MEMBER, SurveyType.IDEA, "Ideias?", null, false, null)))
        .isInstanceOf(NotFoundException.class)
        .hasFieldOrPropertyWithValue("code", "EVENT_NOT_FOUND");
    verify(surveys, never()).save(any());
  }

  @Test
  void showsTheMemberTheResultsAndTheParticipantTheirOwnAnswer() {
    givenEventAndUsers();
    EventSurvey survey = survey();
    when(surveys.findByEvent(event.getId())).thenReturn(List.of(survey));
    when(responses.findAnswersByEvent(event.getId()))
        .thenReturn(Map.of(survey.getId(), List.of("Não", "Sim", "Não")));
    when(responses.findAnswersOf(PARTICIPANT, event.getId()))
        .thenReturn(Map.of(survey.getId(), "Sim"));

    SurveyView forMember = service.list(MEMBER, event.getId()).getFirst();
    SurveyView forParticipant = service.list(PARTICIPANT, event.getId()).getFirst();

    assertThat(forMember.myAnswer()).isNull();
    assertThat(forMember.results().responses()).isEqualTo(3);
    assertThat(forMember.results().counts()).containsExactly(1, 2);
    assertThat(forParticipant.myAnswer()).isEqualTo("Sim");
    assertThat(forParticipant.results()).isNull();
  }

  @Test
  void refusesTheListToAParticipantWhoIsNotConnected() {
    givenEventAndUsers();
    when(connections.isConnected(PARTICIPANT, event.getId())).thenReturn(false);

    assertThatThrownBy(() -> service.list(PARTICIPANT, event.getId()))
        .isInstanceOf(NotAllowedException.class)
        .hasFieldOrPropertyWithValue("code", "NOT_CONNECTED");
    verifyNoInteractions(surveys);
  }

  @Test
  void recordsAConnectedParticipantsAnswer() {
    givenEventAndUsers();
    EventSurvey survey = survey();
    when(surveys.findById(survey.getId())).thenReturn(Optional.of(survey));

    SurveyResponse response =
        service.answer(new AnswerSurveyCommand(survey.getId(), PARTICIPANT, "Sim"));

    assertThat(response.answer()).isEqualTo("Sim");
    assertThat(response.respondedAt()).isEqualTo(NOW);
    verify(responses).save(response);
    assertThat(meters.get("crowded.surveys.answered").tag("type", "CONFIRMATION").counter().count())
        .isOne();
  }

  @Test
  void refusesAnAnswerToAMissingSurveyOrFromAMember() {
    givenEventAndUsers();
    EventSurvey survey = survey();
    when(surveys.findById(survey.getId())).thenReturn(Optional.of(survey));

    assertThatThrownBy(
            () -> service.answer(new AnswerSurveyCommand(UUID.randomUUID(), PARTICIPANT, "Sim")))
        .isInstanceOf(NotFoundException.class)
        .hasFieldOrPropertyWithValue("code", "SURVEY_NOT_FOUND");
    assertThatThrownBy(() -> service.answer(new AnswerSurveyCommand(survey.getId(), MEMBER, "Sim")))
        .isInstanceOf(NotAllowedException.class)
        .hasFieldOrPropertyWithValue("code", "NOT_CONNECTED");
    verifyNoInteractions(responses);
  }

  private EventSurvey survey() {
    return event.publishSurvey(
        SurveyType.CONFIRMATION,
        "A Porta B continua fechada?",
        List.of("Sim", "Não"),
        true,
        null,
        NOW.minusSeconds(60));
  }

  private void givenEventAndUsers() {
    when(events.findById(event.getId())).thenReturn(Optional.of(event));
    when(users.findById(MEMBER))
        .thenReturn(
            Optional.of(User.restore(MEMBER, ORGANIZATION, Role.ORGANIZATION_MEMBER, true)));
    when(users.findById(PARTICIPANT))
        .thenReturn(Optional.of(User.restore(PARTICIPANT, null, Role.PARTICIPANT, true)));
    when(connections.isConnected(PARTICIPANT, event.getId())).thenReturn(true);
  }
}
