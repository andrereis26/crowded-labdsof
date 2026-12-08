package com.crowded.notifications.notification.domain.repository;

import com.crowded.notifications.notification.domain.model.EventNotificationSettings;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port for a participant's notification settings per event. */
public interface EventNotificationSettingsRepository {

  /**
   * The settings of the event that {@code userId} reaches through {@code connectionId}; empty when
   * the connection is not theirs or not to an event they are connected to.
   */
  Optional<EventNotificationSettings> findByConnection(UUID userId, UUID connectionId);

  /** One entry per event {@code userId} is connected to, in the order they connected. */
  List<EventNotificationSettings> findByUser(UUID userId);

  /** Stores every choice of {@code settings} on each of its connections. */
  void save(EventNotificationSettings settings);
}
