package com.crowded.notifications.notification.infrastructure.persistence.mapper;

import com.crowded.notifications.notification.domain.model.EventNotificationSettings;
import com.crowded.notifications.notification.domain.model.NotificationSettings;
import com.crowded.notifications.notification.domain.model.NotificationType;
import com.crowded.notifications.notification.infrastructure.persistence.entity.UserNotificationSettingEntity;
import com.crowded.notifications.notification.infrastructure.persistence.repository.EventSettingRow;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.mapstruct.Mapper;

/** Rebuilds the notification settings from their rows. */
@Mapper
public interface NotificationSettingsPersistenceMapper {

  default NotificationSettings toSettings(UUID userId, List<UserNotificationSettingEntity> rows) {
    Map<NotificationType, Boolean> choices = new EnumMap<>(NotificationType.class);
    rows.forEach(row -> choices.put(row.getType(), row.isEnabled()));
    return NotificationSettings.restore(userId, choices);
  }

  /**
   * One entry per event, in the order of {@code rows}. Connections to one event that disagree, as
   * stored before choices were kept for the whole event, count as on, as when notifying.
   */
  default List<EventNotificationSettings> toEventSettings(UUID userId, List<EventSettingRow> rows) {
    Map<UUID, Set<UUID>> connections = new LinkedHashMap<>();
    Map<UUID, Map<NotificationType, Boolean>> choices = new LinkedHashMap<>();
    for (EventSettingRow row : rows) {
      connections
          .computeIfAbsent(row.getEventId(), event -> new LinkedHashSet<>())
          .add(row.getConnectionId());
      Map<NotificationType, Boolean> event =
          choices.computeIfAbsent(row.getEventId(), id -> new EnumMap<>(NotificationType.class));
      if (row.getType() != null && row.getEnabled() != null) {
        event.merge(NotificationType.valueOf(row.getType()), row.getEnabled(), Boolean::logicalOr);
      }
    }
    List<EventNotificationSettings> settings = new ArrayList<>();
    connections.forEach(
        (eventId, ids) ->
            settings.add(
                EventNotificationSettings.restore(
                    userId, eventId, List.copyOf(ids), choices.get(eventId))));
    return settings;
  }
}
