package com.crowded.notifications.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PushMessageTest {

  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
  private final UUID userId = UUID.randomUUID();
  private final PushDevice device =
      PushDevice.register(userId, new DeviceToken("token"), DevicePlatform.IOS, NOW);

  @Test
  void carriesTheTextAndWhatTheAppOpens() {
    UUID eventId = UUID.randomUUID();
    UUID changeId = UUID.randomUUID();
    Notification notification =
        Notification.create(
            UUID.randomUUID(),
            new Recipient(userId, true),
            eventId,
            NotificationType.OFFICIAL_CHANGE,
            changeId,
            new NotificationText("Cancelado", "A organização cancelou o evento."),
            NOW);

    PushMessage message = PushMessage.of(notification, device);

    assertThat(message.to()).isEqualTo(device.getToken());
    assertThat(message.collapseKey()).isEqualTo(notification.getId().toString());
    assertThat(message.title()).isEqualTo("Cancelado");
    assertThat(message.body()).isEqualTo("A organização cancelou o evento.");
    assertThat(message.data())
        .isEqualTo(
            Map.of(
                "id", notification.getId().toString(),
                "type", "OFFICIAL_CHANGE",
                "eventId", eventId.toString(),
                "createdAt", "2026-12-08T10:00:00Z",
                "causeId", changeId.toString()));
  }

  @Test
  void leavesOutACauseThatIsNotThere() {
    Notification notification =
        Notification.restore(
            UUID.randomUUID(),
            userId,
            UUID.randomUUID(),
            NotificationType.RECOGNITION,
            null,
            new NotificationText("Obrigado", "O teu relato ajudou."),
            "key",
            NOW,
            null,
            null);

    assertThat(PushMessage.of(notification, device).data()).doesNotContainKey("causeId");
  }
}
