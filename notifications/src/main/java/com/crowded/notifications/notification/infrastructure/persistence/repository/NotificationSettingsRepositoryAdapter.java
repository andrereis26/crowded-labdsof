package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.domain.model.NotificationSettings;
import com.crowded.notifications.notification.domain.repository.NotificationSettingsRepository;
import com.crowded.notifications.notification.infrastructure.persistence.mapper.NotificationSettingsPersistenceMapper;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** {@link NotificationSettingsRepository} on {@code user_notification_setting}. */
@Repository
class NotificationSettingsRepositoryAdapter implements NotificationSettingsRepository {

  private final SpringDataNotificationSettingsRepository settings;
  private final NotificationSettingsPersistenceMapper mapper;

  NotificationSettingsRepositoryAdapter(
      SpringDataNotificationSettingsRepository settings,
      NotificationSettingsPersistenceMapper mapper) {
    this.settings = settings;
    this.mapper = mapper;
  }

  @Override
  @Transactional(readOnly = true)
  public NotificationSettings findByUser(UUID userId) {
    return mapper.toSettings(userId, settings.findByUserId(userId));
  }

  @Override
  @Transactional
  public void save(NotificationSettings saved) {
    saved
        .getChoices()
        .forEach(
            (type, enabled) ->
                settings.upsert(UUID.randomUUID(), saved.getUserId(), type.name(), enabled));
  }
}
