package com.crowded.notifications.notification.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * An installation of the mobile app that receives its participant's notifications as push. Its
 * token is unique: registering it again, by another participant too, moves it rather than adding a
 * second device.
 */
public final class PushDevice {

  private final UUID id;
  private final DeviceToken token;
  private UUID userId;
  private DevicePlatform platform;
  private Instant registeredAt;

  private PushDevice(
      UUID id, UUID userId, DeviceToken token, DevicePlatform platform, Instant registeredAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.userId = Objects.requireNonNull(userId, "userId");
    this.token = Objects.requireNonNull(token, "token");
    this.platform = Objects.requireNonNull(platform, "platform");
    this.registeredAt = Objects.requireNonNull(registeredAt, "registeredAt");
  }

  /** The device of {@code userId} that the app registered with {@code token}. */
  public static PushDevice register(
      UUID userId, DeviceToken token, DevicePlatform platform, Instant now) {
    return new PushDevice(UUID.randomUUID(), userId, token, platform, now);
  }

  /** A device as stored. */
  public static PushDevice restore(
      UUID id, UUID userId, DeviceToken token, DevicePlatform platform, Instant registeredAt) {
    return new PushDevice(id, userId, token, platform, registeredAt);
  }

  /**
   * Registers it again for {@code userId}, who signed in on it: from now on only they receive its
   * pushes.
   */
  public void registerAgain(UUID userId, DevicePlatform platform, Instant now) {
    this.userId = Objects.requireNonNull(userId, "userId");
    this.platform = Objects.requireNonNull(platform, "platform");
    this.registeredAt = Objects.requireNonNull(now, "now");
  }

  /** Whether {@code userId} registered it: nobody else may remove it. */
  public boolean isOf(UUID userId) {
    return this.userId.equals(userId);
  }

  public UUID getId() {
    return id;
  }

  public UUID getUserId() {
    return userId;
  }

  public DeviceToken getToken() {
    return token;
  }

  public DevicePlatform getPlatform() {
    return platform;
  }

  public Instant getRegisteredAt() {
    return registeredAt;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof PushDevice device && id.equals(device.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "PushDevice[" + id + ", " + platform + " of " + userId + "]";
  }
}
