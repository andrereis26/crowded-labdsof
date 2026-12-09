package com.crowded.notifications.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PushDeliveryTest {

  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

  private final Notification notification =
      Notification.create(
          UUID.randomUUID(),
          new Recipient(UUID.randomUUID(), true),
          UUID.randomUUID(),
          NotificationType.OFFICIAL_CHANGE,
          UUID.randomUUID(),
          new NotificationText("Cancelado", "A organização cancelou o evento."),
          NOW);
  private final PushDevice device =
      PushDevice.register(
          notification.getUserId(), new DeviceToken("token"), DevicePlatform.ANDROID, NOW);

  @Test
  void isDueAtOnceWhenScheduled() {
    PushDelivery delivery = PushDelivery.schedule(notification, device, NOW);

    assertThat(delivery.getNotificationId()).isEqualTo(notification.getId());
    assertThat(delivery.getDeviceId()).isEqualTo(device.getId());
    assertThat(delivery.getStatus()).isEqualTo(PushDeliveryStatus.PENDING);
    assertThat(delivery.getAttempts()).isZero();
    assertThat(delivery.isDue(NOW)).isTrue();
    assertThat(delivery.isDue(NOW.minusSeconds(1))).isFalse();
  }

  @Test
  void aClaimedAttemptIsNotDueAgainUntilItsClaimTimesOut() {
    PushDelivery delivery = PushDelivery.schedule(notification, device, NOW);

    delivery.claim(notification, device, NOW);

    assertThat(delivery.getAttempts()).isOne();
    assertThat(delivery.isDue(NOW)).isFalse();
    assertThat(delivery.isDue(NOW.plus(PushDelivery.CLAIM_TIMEOUT))).isTrue();
    assertThatThrownBy(() -> delivery.claim(notification, device, NOW))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void aSentPushIsNeverDueAgain() {
    PushDelivery delivery = PushDelivery.schedule(notification, device, NOW);
    delivery.claim(notification, device, NOW);

    delivery.sent(NOW.plusSeconds(1));

    assertThat(delivery.getStatus()).isEqualTo(PushDeliveryStatus.SENT);
    assertThat(delivery.getSentAt()).isEqualTo(NOW.plusSeconds(1));
    assertThat(delivery.getNextAttemptAt()).isNull();
    assertThat(delivery.isDue(NOW.plus(Duration.ofDays(1)))).isFalse();
    assertThat(delivery.isAbandoned()).isFalse();
    assertThatThrownBy(() -> delivery.sent(NOW)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> delivery.failed(NOW)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void aFailedAttemptIsRetriedWithBackoffThenAbandoned() {
    PushDelivery delivery = PushDelivery.schedule(notification, device, NOW);
    Instant at = NOW;
    Duration[] waits = {
      Duration.ofSeconds(10),
      Duration.ofSeconds(30),
      Duration.ofSeconds(90),
      Duration.ofSeconds(270),
      Duration.ofMinutes(10)
    };

    for (Duration wait : waits) {
      delivery.claim(notification, device, at);
      delivery.failed(at);
      assertThat(delivery.getNextAttemptAt()).isEqualTo(at.plus(wait));
      assertThat(delivery.isDue(at.plus(wait).minusMillis(1))).isFalse();
      at = at.plus(wait);
    }
    delivery.claim(notification, device, at);
    delivery.failed(at);

    assertThat(delivery.getAttempts()).isEqualTo(PushDelivery.MAX_ATTEMPTS);
    assertThat(delivery.getStatus()).isEqualTo(PushDeliveryStatus.FAILED);
    assertThat(delivery.isAbandoned()).isTrue();
    assertThat(delivery.getNextAttemptAt()).isNull();
    assertThat(delivery.isDue(at.plus(Duration.ofDays(1)))).isFalse();
  }

  @Test
  void aClaimGivesTheMessageForTheRecipientsDevice() {
    PushDelivery delivery = PushDelivery.schedule(notification, device, NOW);

    assertThat(delivery.claim(notification, device, NOW))
        .hasValueSatisfying(
            message -> {
              assertThat(message.to()).isEqualTo(device.getToken());
              assertThat(message.collapseKey()).isEqualTo(notification.getId().toString());
            });
  }

  @Test
  void aDeviceThatChangedHandsGetsNothingAndThePushIsAbandoned() {
    PushDelivery delivery = PushDelivery.schedule(notification, device, NOW);
    device.registerAgain(UUID.randomUUID(), DevicePlatform.ANDROID, NOW);

    assertThat(delivery.claim(notification, device, NOW)).isEmpty();
    assertThat(delivery.isAbandoned()).isTrue();
    assertThat(delivery.getAttempts()).isZero();
    assertThat(delivery.isDue(NOW.plus(Duration.ofDays(1)))).isFalse();
  }

  @Test
  void attemptsThatNeverReportBackAreAbandonedAfterTheLast() {
    PushDelivery delivery = PushDelivery.schedule(notification, device, NOW);
    Instant at = NOW;
    for (int attempt = 0; attempt < PushDelivery.MAX_ATTEMPTS; attempt++) {
      assertThat(delivery.claim(notification, device, at)).isPresent();
      at = at.plus(PushDelivery.CLAIM_TIMEOUT);
    }

    assertThat(delivery.claim(notification, device, at)).isEmpty();
    assertThat(delivery.isAbandoned()).isTrue();
    assertThat(delivery.getAttempts()).isEqualTo(PushDelivery.MAX_ATTEMPTS);
  }

  @Test
  void refusesToClaimForAnotherNotificationOrDevice() {
    PushDelivery delivery = PushDelivery.schedule(notification, device, NOW);
    PushDevice other =
        PushDevice.register(
            notification.getUserId(), new DeviceToken("other"), DevicePlatform.IOS, NOW);

    assertThatThrownBy(() -> delivery.claim(notification, other, NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(delivery.getAttempts()).isZero();
  }

  @Test
  void theBackoffNeverExceedsTenMinutes() {
    assertThat(PushDelivery.backoff(1)).isEqualTo(Duration.ofSeconds(10));
    assertThat(PushDelivery.backoff(20)).isEqualTo(Duration.ofMinutes(10));
  }

  @Test
  void aStoredPushKeepsItsProgressAndOnlyAPendingOneHasANextAttempt() {
    UUID id = UUID.randomUUID();
    PushDelivery stored =
        PushDelivery.restore(
            id, notification.getId(), device.getId(), PushDeliveryStatus.PENDING, 2, NOW, null);

    assertThat(stored.getAttempts()).isEqualTo(2);
    assertThat(stored)
        .isEqualTo(
            PushDelivery.restore(
                id, notification.getId(), device.getId(), PushDeliveryStatus.SENT, 3, null, NOW));
    assertThat(stored.hashCode()).isEqualTo(id.hashCode());
    assertThat(stored.toString()).contains("PENDING");
    assertThatThrownBy(
            () ->
                PushDelivery.restore(
                    id, notification.getId(), device.getId(), PushDeliveryStatus.SENT, 1, NOW, NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                PushDelivery.restore(
                    id,
                    notification.getId(),
                    device.getId(),
                    PushDeliveryStatus.PENDING,
                    -1,
                    NOW,
                    null))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
