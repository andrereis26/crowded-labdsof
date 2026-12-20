package com.crowded.core.outbox.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.crowded.core.outbox.domain.model.NotificationRequested;
import com.crowded.core.outbox.domain.repository.OutboxRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class NotificationRequesterTest {

  @Test
  void putsANotificationRequestForEveryConnectedParticipantInTheOutbox() {
    OutboxRepository outbox = mock(OutboxRepository.class);
    UUID event = UUID.randomUUID();
    UUID cause = UUID.randomUUID();

    NotificationRequested message =
        new NotificationRequester(outbox).request("OFFICIAL_CHANGE", event, cause);

    assertThat(message.type()).isEqualTo("OFFICIAL_CHANGE");
    assertThat(message.eventId()).isEqualTo(event);
    assertThat(message.causeId()).isEqualTo(cause);
    assertThat(message.userIds()).isEmpty();
    verify(outbox).add(message);
  }

  @Test
  void asksToNotifyOnlyTheGivenUsersAndNobodyWhenThereAreNone() {
    OutboxRepository outbox = mock(OutboxRepository.class);
    NotificationRequester requester = new NotificationRequester(outbox);
    UUID event = UUID.randomUUID();
    UUID cause = UUID.randomUUID();
    UUID reporter = UUID.randomUUID();

    requester.requestFor("INCIDENT_STATUS", event, cause, List.of());
    verifyNoInteractions(outbox);

    requester.requestFor("INCIDENT_STATUS", event, cause, List.of(reporter));
    ArgumentCaptor<NotificationRequested> sent =
        ArgumentCaptor.forClass(NotificationRequested.class);
    verify(outbox).add(sent.capture());
    assertThat(sent.getValue().userIds()).containsExactly(reporter);
    assertThat(sent.getValue().causeId()).isEqualTo(cause);
  }
}
