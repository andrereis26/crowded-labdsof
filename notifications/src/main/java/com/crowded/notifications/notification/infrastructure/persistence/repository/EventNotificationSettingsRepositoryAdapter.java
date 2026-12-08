package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.domain.model.EventNotificationSettings;
import com.crowded.notifications.notification.domain.repository.EventNotificationSettingsRepository;
import com.crowded.notifications.notification.infrastructure.persistence.mapper.NotificationSettingsPersistenceMapper;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** {@link EventNotificationSettingsRepository} on {@code event_notification_setting}. */
@Repository
class EventNotificationSettingsRepositoryAdapter implements EventNotificationSettingsRepository {

  private final SpringDataEventNotificationSettingsRepository settings;
  private final NotificationSettingsPersistenceMapper mapper;

  EventNotificationSettingsRepositoryAdapter(
      SpringDataEventNotificationSettingsRepository settings,
      NotificationSettingsPersistenceMapper mapper) {
    this.settings = settings;
    this.mapper = mapper;
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<EventNotificationSettings> findByConnection(UUID userId, UUID connectionId) {
    return findByUser(userId).stream()
        .filter(event -> event.isReachedThrough(connectionId))
        .findFirst();
  }

  @Override
  @Transactional(readOnly = true)
  public List<EventNotificationSettings> findByUser(UUID userId) {
    return mapper.toEventSettings(userId, settings.findByUser(userId));
  }

  @Override
  @Transactional
  public void save(EventNotificationSettings saved) {
    for (UUID connectionId : saved.getConnectionIds()) {
      saved
          .getChoices()
          .forEach(
              (type, enabled) ->
                  settings.upsert(UUID.randomUUID(), connectionId, type.name(), enabled));
    }
  }
}
