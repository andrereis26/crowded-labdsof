package com.crowded.notifications.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NotificationSettingsTest {

  private static final UUID ANA = UUID.randomUUID();

  @Test
  void everyTypeIsOnUntilTheParticipantChangesIt() {
    NotificationSettings settings = NotificationSettings.allOn(ANA);

    assertThat(Arrays.stream(NotificationType.values()).allMatch(settings::isOn)).isTrue();
    assertThat(settings.getChoices()).isEmpty();
  }

  @Test
  void turningATypeOffAndOnAgainKeepsTheChoice() {
    NotificationSettings settings = NotificationSettings.allOn(ANA);

    settings.turnOff(NotificationType.WEATHER_WARNING);
    assertThat(settings.isOn(NotificationType.WEATHER_WARNING)).isFalse();
    assertThat(settings.isOn(NotificationType.OFFICIAL_CHANGE)).isTrue();

    settings.turnOn(NotificationType.WEATHER_WARNING);
    assertThat(settings.getChoices())
        .containsExactly(Map.entry(NotificationType.WEATHER_WARNING, true));
  }

  @Test
  void restoredChoicesAreKeptAndTheStoredMapIsNotShared() {
    Map<NotificationType, Boolean> stored =
        new java.util.HashMap<>(Map.of(NotificationType.RECOGNITION, false));
    NotificationSettings settings = NotificationSettings.restore(ANA, stored);
    stored.put(NotificationType.RECOGNITION, true);

    assertThat(settings.isOn(NotificationType.RECOGNITION)).isFalse();
    assertThat(settings)
        .isEqualTo(NotificationSettings.allOn(ANA))
        .hasSameHashCodeAs(NotificationSettings.allOn(ANA));
    assertThat(settings.getUserId()).isEqualTo(ANA);
  }
}
