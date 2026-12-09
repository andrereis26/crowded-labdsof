package com.crowded.notifications.notification.application.service;

import com.crowded.notifications.notification.application.dto.PendingPush;
import com.crowded.notifications.notification.application.dto.PushOutcome;
import com.crowded.notifications.notification.domain.model.Notification;
import com.crowded.notifications.notification.domain.model.PushDelivery;
import com.crowded.notifications.notification.domain.model.PushDevice;
import com.crowded.notifications.notification.domain.model.PushMessage;
import com.crowded.notifications.notification.domain.model.PushResult;
import com.crowded.notifications.notification.domain.repository.NotificationRepository;
import com.crowded.notifications.notification.domain.repository.PushDeliveryRepository;
import com.crowded.notifications.notification.domain.repository.PushDeviceRepository;
import com.crowded.notifications.notification.domain.repository.PushSender;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends the pushes that are due, apart from the message that created their notification: a push
 * provider outage only delays them, and the notification center has them meanwhile.
 */
@Service
public class PushDispatcher {

  private static final Logger log = LoggerFactory.getLogger(PushDispatcher.class);

  private final PushDeliveryRepository deliveries;
  private final PushDeviceRepository devices;
  private final NotificationRepository notifications;
  private final PushSender sender;
  private final Clock clock;

  PushDispatcher(
      PushDeliveryRepository deliveries,
      PushDeviceRepository devices,
      NotificationRepository notifications,
      PushSender sender,
      Clock clock) {
    this.deliveries = deliveries;
    this.devices = devices;
    this.notifications = notifications;
    this.sender = sender;
    this.clock = clock;
  }

  /**
   * Claims up to {@code limit} pushes that are due, so no other instance sends them meanwhile, and
   * returns what each sends. Sending happens after this transaction, so a slow provider holds no
   * lock.
   */
  @Transactional
  public List<PendingPush> claimDue(int limit) {
    Instant now = clock.instant();
    List<PendingPush> claimed = new ArrayList<>();
    for (PushDelivery delivery : deliveries.lockDue(now, limit)) {
      // Both exist: their foreign keys delete the push with them.
      Optional<Notification> notification = notifications.findById(delivery.getNotificationId());
      Optional<PushDevice> device = devices.findById(delivery.getDeviceId());
      if (notification.isEmpty() || device.isEmpty()) {
        continue;
      }
      Optional<PushMessage> message = delivery.claim(notification.get(), device.get(), now);
      deliveries.save(delivery);
      message.ifPresentOrElse(
          send -> claimed.add(new PendingPush(delivery, send)),
          () ->
              log.warn(
                  "Gave up pushing notification {} to device {}: it changed hands or {} attempts"
                      + " never reported back",
                  delivery.getNotificationId(),
                  delivery.getDeviceId(),
                  delivery.getAttempts()));
    }
    return claimed;
  }

  /** Sends one claimed push once and records the result; a failure is retried later. */
  public PushOutcome deliver(PendingPush push) {
    PushDelivery delivery = push.delivery();
    PushResult result = sender.send(push.message());
    Instant now = clock.instant();
    return switch (result) {
      case SENT -> {
        delivery.sent(now);
        deliveries.save(delivery);
        log.info(
            "Pushed notification {} to device {}",
            delivery.getNotificationId(),
            delivery.getDeviceId());
        yield PushOutcome.SENT;
      }
      case TOKEN_INVALID -> {
        devices.remove(delivery.getDeviceId());
        log.info(
            "Removed device {}: the push provider no longer knows its token",
            delivery.getDeviceId());
        yield PushOutcome.DEVICE_REMOVED;
      }
      case UNAVAILABLE -> {
        delivery.failed(now);
        deliveries.save(delivery);
        if (delivery.isAbandoned()) {
          log.error(
              "Gave up pushing notification {} to device {} after {} attempts",
              delivery.getNotificationId(),
              delivery.getDeviceId(),
              delivery.getAttempts());
          yield PushOutcome.ABANDONED;
        }
        log.warn(
            "Push of notification {} to device {} failed (attempt {}); next at {}",
            delivery.getNotificationId(),
            delivery.getDeviceId(),
            delivery.getAttempts(),
            delivery.getNextAttemptAt());
        yield PushOutcome.RETRYING;
      }
    };
  }
}
