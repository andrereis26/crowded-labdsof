package com.crowded.notifications.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EventNotificationSettingsTest {

  private static final UUID ANA = UUID.randomUUID();
  private static final UUID EVENT = UUID.randomUUID();
  private static final UUID TICKET = UUID.randomUUID();
  private static final UUID SECOND_TICKET = UUID.randomUUID();

  @Test
  void aTypeNotChangedForTheEventFollowsTheOverallSetting() {
    EventNotificationSettings settings =
        EventNotificationSettings.restore(ANA, EVENT, List.of(TICKET), Map.of());

    assertThat(settings.choiceFor(NotificationType.OFFICIAL_CHANGE)).isEmpty();
  }

  @Test
  void turningATypeOffOrOnForTheEventIsKeptForEveryConnection() {
    EventNotificationSettings settings =
        EventNotificationSettings.restore(ANA, EVENT, List.of(TICKET, SECOND_TICKET), Map.of());

    settings.turnOff(NotificationType.OPERATIONAL_ALERT);
    assertThat(settings.choiceFor(NotificationType.OPERATIONAL_ALERT)).contains(false);

    settings.turnOn(NotificationType.OPERATIONAL_ALERT);
    assertThat(settings.choiceFor(NotificationType.OPERATIONAL_ALERT)).contains(true);
    assertThat(settings.getChoices())
        .containsExactly(Map.entry(NotificationType.OPERATIONAL_ALERT, true));
    assertThat(settings.getConnectionIds()).containsExactly(TICKET, SECOND_TICKET);
  }

  @Test
  void itIsReachedOnlyThroughTheParticipantsConnections() {
    EventNotificationSettings settings =
        EventNotificationSettings.restore(ANA, EVENT, List.of(TICKET), Map.of());

    assertThat(settings.isReachedThrough(TICKET)).isTrue();
    assertThat(settings.isReachedThrough(SECOND_TICKET)).isFalse();
  }

  @Test
  void aParticipantReachesTheEventThroughAtLeastOneConnection() {
    assertThatThrownBy(() -> EventNotificationSettings.restore(ANA, EVENT, List.of(), Map.of()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void itIsTheSameSettingsForTheSameParticipantAndEvent() {
    EventNotificationSettings one =
        EventNotificationSettings.restore(ANA, EVENT, List.of(TICKET), Map.of());
    EventNotificationSettings other =
        EventNotificationSettings.restore(
            ANA, EVENT, List.of(SECOND_TICKET), Map.of(NotificationType.RECOGNITION, false));

    assertThat(one).isEqualTo(other).hasSameHashCodeAs(other);
    assertThat(one)
        .isNotEqualTo(
            EventNotificationSettings.restore(ANA, UUID.randomUUID(), List.of(TICKET), Map.of()));
    assertThat(one.getUserId()).isEqualTo(ANA);
    assertThat(one.getEventId()).isEqualTo(EVENT);
  }
}
