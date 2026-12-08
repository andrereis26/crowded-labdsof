package com.crowded.notifications.notification.domain.model;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A participant's notification choices for one event, which win over their overall settings. They
 * hold for every connection the participant has to the event, such as two tickets, so the event is
 * notified once and as chosen.
 */
public final class EventNotificationSettings {

  private final UUID userId;
  private final UUID eventId;
  private final List<UUID> connectionIds;
  private final Map<NotificationType, Boolean> choices;

  private EventNotificationSettings(
      UUID userId, UUID eventId, List<UUID> connectionIds, Map<NotificationType, Boolean> choices) {
    this.userId = Objects.requireNonNull(userId, "userId");
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.connectionIds = List.copyOf(connectionIds);
    if (this.connectionIds.isEmpty()) {
      throw new IllegalArgumentException("A participant reaches an event through a connection.");
    }
    this.choices = new EnumMap<>(NotificationType.class);
    this.choices.putAll(Objects.requireNonNull(choices, "choices"));
  }

  /**
   * Settings as stored.
   *
   * @param connectionIds the participant's connections to the event, at least one
   * @param choices the types the participant changed for this event, with their choice
   */
  public static EventNotificationSettings restore(
      UUID userId, UUID eventId, List<UUID> connectionIds, Map<NotificationType, Boolean> choices) {
    return new EventNotificationSettings(userId, eventId, connectionIds, choices);
  }

  /** Whether {@code connectionId} is one of the participant's connections to this event. */
  public boolean isReachedThrough(UUID connectionId) {
    return connectionIds.contains(connectionId);
  }

  /** The choice for {@code type} on this event; empty when the overall setting applies. */
  public Optional<Boolean> choiceFor(NotificationType type) {
    return Optional.ofNullable(choices.get(Objects.requireNonNull(type, "type")));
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

  public UUID getEventId() {
    return eventId;
  }

  public List<UUID> getConnectionIds() {
    return connectionIds;
  }

  /** The types the participant changed for this event, for the persistence mapper. */
  public Map<NotificationType, Boolean> getChoices() {
    return Collections.unmodifiableMap(choices);
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof EventNotificationSettings settings
        && userId.equals(settings.userId)
        && eventId.equals(settings.eventId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(userId, eventId);
  }
}
