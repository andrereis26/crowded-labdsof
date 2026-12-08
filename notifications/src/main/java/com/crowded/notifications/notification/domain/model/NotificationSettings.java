package com.crowded.notifications.notification.domain.model;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * A participant's overall notification choices, for every event they have not chosen otherwise. A
 * type they never changed is on.
 */
public final class NotificationSettings {

  private final UUID userId;
  private final Map<NotificationType, Boolean> choices;

  private NotificationSettings(UUID userId, Map<NotificationType, Boolean> choices) {
    this.userId = Objects.requireNonNull(userId, "userId");
    this.choices = new EnumMap<>(NotificationType.class);
    this.choices.putAll(Objects.requireNonNull(choices, "choices"));
  }

  /** The settings of a participant who has changed nothing: every type on. */
  public static NotificationSettings allOn(UUID userId) {
    return new NotificationSettings(userId, Map.of());
  }

  /**
   * Settings as stored.
   *
   * @param choices the types the participant changed, with their choice
   */
  public static NotificationSettings restore(UUID userId, Map<NotificationType, Boolean> choices) {
    return new NotificationSettings(userId, choices);
  }

  public boolean isOn(NotificationType type) {
    return choices.getOrDefault(Objects.requireNonNull(type, "type"), true);
  }

  public void turnOn(NotificationType type) {
    choices.put(Objects.requireNonNull(type, "type"), true);
  }

  public void turnOff(NotificationType type) {
    choices.put(Objects.requireNonNull(type, "type"), false);
  }

  public UUID getUserId() {
    return userId;
  }

  /** The types the participant changed, for the persistence mapper. */
  public Map<NotificationType, Boolean> getChoices() {
    return Collections.unmodifiableMap(choices);
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof NotificationSettings settings && userId.equals(settings.userId);
  }

  @Override
  public int hashCode() {
    return userId.hashCode();
  }
}
