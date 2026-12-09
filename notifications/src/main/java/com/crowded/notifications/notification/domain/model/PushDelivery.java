package com.crowded.notifications.notification.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The push of one notification to one device. A failed attempt is retried with exponential backoff
 * until {@link #MAX_ATTEMPTS}; a claimed attempt that never reports back is tried again after
 * {@link #CLAIM_TIMEOUT}, so a sender that stopped half-way loses no push. It only ever reaches the
 * notification's recipient: a device that changed hands meanwhile gets nothing.
 */
public final class PushDelivery {

  /** About 17 minutes of attempts: later than that, the push no longer helps. */
  public static final int MAX_ATTEMPTS = 6;

  static final Duration FIRST_RETRY = Duration.ofSeconds(10);
  static final Duration LONGEST_RETRY = Duration.ofMinutes(10);
  static final Duration CLAIM_TIMEOUT = Duration.ofMinutes(2);

  private final UUID id;
  private final UUID notificationId;
  private final UUID deviceId;
  private PushDeliveryStatus status;
  private int attempts;
  private Instant nextAttemptAt;
  private Instant sentAt;

  private PushDelivery(
      UUID id,
      UUID notificationId,
      UUID deviceId,
      PushDeliveryStatus status,
      int attempts,
      Instant nextAttemptAt,
      Instant sentAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.notificationId = Objects.requireNonNull(notificationId, "notificationId");
    this.deviceId = Objects.requireNonNull(deviceId, "deviceId");
    this.status = Objects.requireNonNull(status, "status");
    if (attempts < 0) {
      throw new IllegalArgumentException("attempts must not be negative");
    }
    if ((status == PushDeliveryStatus.PENDING) != (nextAttemptAt != null)) {
      throw new IllegalArgumentException("Only a pending push has a next attempt");
    }
    this.attempts = attempts;
    this.nextAttemptAt = nextAttemptAt;
    this.sentAt = sentAt;
  }

  /** The push of {@code notification} to {@code device}, due at once. */
  public static PushDelivery schedule(Notification notification, PushDevice device, Instant now) {
    return new PushDelivery(
        UUID.randomUUID(),
        notification.getId(),
        device.getId(),
        PushDeliveryStatus.PENDING,
        0,
        Objects.requireNonNull(now, "now"),
        null);
  }

  /** A push as stored. */
  public static PushDelivery restore(
      UUID id,
      UUID notificationId,
      UUID deviceId,
      PushDeliveryStatus status,
      int attempts,
      Instant nextAttemptAt,
      Instant sentAt) {
    return new PushDelivery(id, notificationId, deviceId, status, attempts, nextAttemptAt, sentAt);
  }

  /** Whether an attempt is due at {@code now}. */
  public boolean isDue(Instant now) {
    return status == PushDeliveryStatus.PENDING && !nextAttemptAt.isAfter(now);
  }

  /**
   * Starts an attempt at {@code now}. Until it reports back, nobody else starts one; if it never
   * does, the push is due again after {@link #CLAIM_TIMEOUT}.
   *
   * @param notification the notification it pushes
   * @param device the device it goes to, as registered now
   * @return what to send; empty when the push is abandoned instead, because the device now belongs
   *     to someone other than the recipient or {@link #MAX_ATTEMPTS} attempts never reported back
   * @throws IllegalStateException when no attempt is due
   * @throws IllegalArgumentException when the notification or the device is not this push's
   */
  public Optional<PushMessage> claim(Notification notification, PushDevice device, Instant now) {
    if (!isDue(now)) {
      throw new IllegalStateException("No attempt of " + this + " is due at " + now);
    }
    if (!notification.getId().equals(notificationId) || !device.getId().equals(deviceId)) {
      throw new IllegalArgumentException(this + " is not the push of " + notification);
    }
    if (!device.isOf(notification.getUserId()) || attempts >= MAX_ATTEMPTS) {
      abandon();
      return Optional.empty();
    }
    attempts++;
    nextAttemptAt = now.plus(CLAIM_TIMEOUT);
    return Optional.of(PushMessage.of(notification, device));
  }

  /** FCM accepted the attempt. */
  public void sent(Instant now) {
    requirePending();
    status = PushDeliveryStatus.SENT;
    sentAt = Objects.requireNonNull(now, "now");
    nextAttemptAt = null;
  }

  /**
   * The attempt failed: it is retried later, 10 s after the first attempt and three times longer
   * each time up to 10 minutes, or abandoned after {@link #MAX_ATTEMPTS}.
   */
  public void failed(Instant now) {
    requirePending();
    if (attempts >= MAX_ATTEMPTS) {
      abandon();
      return;
    }
    nextAttemptAt = Objects.requireNonNull(now, "now").plus(backoff(attempts));
  }

  private void abandon() {
    status = PushDeliveryStatus.FAILED;
    nextAttemptAt = null;
  }

  /** Whether it was given up: every attempt failed, or its device changed hands. */
  public boolean isAbandoned() {
    return status == PushDeliveryStatus.FAILED;
  }

  /** The wait after the {@code attempts}-th failed attempt. */
  static Duration backoff(int attempts) {
    Duration wait = FIRST_RETRY;
    for (int i = 1; i < attempts && wait.compareTo(LONGEST_RETRY) < 0; i++) {
      wait = wait.multipliedBy(3);
    }
    return wait.compareTo(LONGEST_RETRY) < 0 ? wait : LONGEST_RETRY;
  }

  private void requirePending() {
    if (status != PushDeliveryStatus.PENDING) {
      throw new IllegalStateException(this + " is already " + status);
    }
  }

  public UUID getId() {
    return id;
  }

  public UUID getNotificationId() {
    return notificationId;
  }

  public UUID getDeviceId() {
    return deviceId;
  }

  public PushDeliveryStatus getStatus() {
    return status;
  }

  public int getAttempts() {
    return attempts;
  }

  /** When the next attempt is due; null once sent or abandoned. */
  public Instant getNextAttemptAt() {
    return nextAttemptAt;
  }

  /** When FCM accepted it; null until then. */
  public Instant getSentAt() {
    return sentAt;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof PushDelivery delivery && id.equals(delivery.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "PushDelivery[" + id + ", " + status + " after " + attempts + " attempt(s)]";
  }
}
