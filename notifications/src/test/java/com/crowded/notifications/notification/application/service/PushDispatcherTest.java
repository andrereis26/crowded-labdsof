package com.crowded.notifications.notification.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.notifications.notification.application.dto.PendingPush;
import com.crowded.notifications.notification.application.dto.PushOutcome;
import com.crowded.notifications.notification.domain.model.DevicePlatform;
import com.crowded.notifications.notification.domain.model.DeviceToken;
import com.crowded.notifications.notification.domain.model.Notification;
import com.crowded.notifications.notification.domain.model.NotificationText;
import com.crowded.notifications.notification.domain.model.NotificationType;
import com.crowded.notifications.notification.domain.model.PushDelivery;
import com.crowded.notifications.notification.domain.model.PushDeliveryStatus;
import com.crowded.notifications.notification.domain.model.PushDevice;
import com.crowded.notifications.notification.domain.model.PushMessage;
import com.crowded.notifications.notification.domain.model.PushResult;
import com.crowded.notifications.notification.domain.model.Recipient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PushDispatcherTest {

  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

  private final InMemoryNotifications notifications = new InMemoryNotifications();
  private final InMemoryPush push = new InMemoryPush();
  private final List<PushMessage> sent = new ArrayList<>();
  private final Deque<PushResult> answers = new ArrayDeque<>();
  private final MutableClock clock = new MutableClock(NOW);
  private final PushDispatcher dispatcher =
      new PushDispatcher(
          push,
          push,
          notifications,
          message -> {
            sent.add(message);
            return answers.isEmpty() ? PushResult.SENT : answers.poll();
          },
          clock);

  private final Notification notification =
      Notification.create(
          UUID.randomUUID(),
          new Recipient(UUID.randomUUID(), true),
          UUID.randomUUID(),
          NotificationType.OPERATIONAL_ALERT,
          UUID.randomUUID(),
          new NotificationText("Entrada fechada", "Usem a Porta B."),
          NOW);
  private final PushDevice device =
      PushDevice.register(
          notification.getUserId(), new DeviceToken("token-1"), DevicePlatform.ANDROID, NOW);
  private final PushDelivery delivery = PushDelivery.schedule(notification, device, NOW);

  PushDispatcherTest() {
    notifications.addIfAbsent(notification);
    push.save(device);
    push.addAll(List.of(delivery));
  }

  @Test
  void claimsWhatIsDueOnceAndSendsTheNotificationToTheDevice() {
    List<PendingPush> claimed = dispatcher.claimDue(10);

    assertThat(claimed)
        .singleElement()
        .satisfies(
            p -> {
              assertThat(p.message().to()).isEqualTo(device.getToken());
              assertThat(p.message().title()).isEqualTo("Entrada fechada");
            });
    assertThat(dispatcher.claimDue(10)).isEmpty();

    assertThat(dispatcher.deliver(claimed.get(0))).isEqualTo(PushOutcome.SENT);
    assertThat(sent).hasSize(1);
    assertThat(push.deliveries.get(delivery.getId()).getStatus())
        .isEqualTo(PushDeliveryStatus.SENT);
  }

  @Test
  void claimsNoMoreThanTheLimit() {
    PushDevice other =
        PushDevice.register(
            notification.getUserId(), new DeviceToken("token-2"), DevicePlatform.IOS, NOW);
    push.save(other);
    push.addAll(List.of(PushDelivery.schedule(notification, other, NOW)));

    assertThat(dispatcher.claimDue(1)).hasSize(1);
    assertThat(dispatcher.claimDue(1)).hasSize(1);
    assertThat(dispatcher.claimDue(1)).isEmpty();
  }

  @Test
  void anUnavailableProviderIsRetriedLaterThenAbandoned() {
    for (int attempt = 1; attempt < PushDelivery.MAX_ATTEMPTS; attempt++) {
      answers.add(PushResult.UNAVAILABLE);
      assertThat(dispatcher.deliver(dispatcher.claimDue(10).get(0)))
          .isEqualTo(PushOutcome.RETRYING);
      assertThat(dispatcher.claimDue(10)).isEmpty();
      clock.advance(Duration.ofMinutes(10));
    }
    answers.add(PushResult.UNAVAILABLE);

    assertThat(dispatcher.deliver(dispatcher.claimDue(10).get(0))).isEqualTo(PushOutcome.ABANDONED);
    assertThat(push.deliveries.get(delivery.getId()).isAbandoned()).isTrue();
    assertThat(notifications.stored).containsExactly(notification);
  }

  @Test
  void aTokenTheProviderNoLongerKnowsRemovesTheDeviceAndItsPushes() {
    answers.add(PushResult.TOKEN_INVALID);

    assertThat(dispatcher.deliver(dispatcher.claimDue(10).get(0)))
        .isEqualTo(PushOutcome.DEVICE_REMOVED);
    assertThat(push.devices).isEmpty();
    assertThat(push.deliveries).isEmpty();
  }

  @Test
  void aPhoneThatChangedHandsNeverGetsThePreviousOwnersPush() {
    answers.add(PushResult.UNAVAILABLE);
    dispatcher.deliver(dispatcher.claimDue(10).get(0));
    device.registerAgain(UUID.randomUUID(), DevicePlatform.ANDROID, NOW);
    push.save(device);
    clock.advance(Duration.ofMinutes(1));

    assertThat(dispatcher.claimDue(10)).isEmpty();
    assertThat(sent).hasSize(1);
    assertThat(push.deliveries.get(delivery.getId()).isAbandoned()).isTrue();
  }

  @Test
  void aPushRemovedWithItsDeviceWhileSendingStaysRemoved() {
    PendingPush claimed = dispatcher.claimDue(10).get(0);
    push.remove(device.getId());

    assertThat(dispatcher.deliver(claimed)).isEqualTo(PushOutcome.SENT);
    assertThat(push.deliveries).isEmpty();
  }

  /** A clock the test moves forward. */
  private static final class MutableClock extends Clock {
    private Instant now;

    MutableClock(Instant now) {
      this.now = now;
    }

    void advance(Duration by) {
      now = now.plus(by);
    }

    @Override
    public ZoneId getZone() {
      return ZoneId.of("UTC");
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
