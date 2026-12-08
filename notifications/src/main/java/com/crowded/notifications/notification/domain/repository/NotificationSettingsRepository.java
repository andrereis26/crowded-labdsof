package com.crowded.notifications.notification.domain.repository;

import com.crowded.notifications.notification.domain.model.NotificationSettings;
import java.util.UUID;

/** Port for a participant's overall notification settings. */
public interface NotificationSettingsRepository {

  /** The settings of {@code userId}; every type on when they changed nothing. */
  NotificationSettings findByUser(UUID userId);

  /** Stores every choice of {@code settings}, replacing the stored ones. */
  void save(NotificationSettings settings);
}
