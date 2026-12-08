package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.infrastructure.persistence.entity.EventNotificationSettingEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Spring Data access to {@code event_notification_setting} and Core's connections. */
interface SpringDataEventNotificationSettingsRepository
    extends Repository<EventNotificationSettingEntity, UUID> {

  /**
   * The user's connections through a ticket or the access code, the ones that receive
   * notifications, each with its stored choices, in the order they connected.
   */
  @Query(
      value =
          """
          SELECT c.id AS "connectionId", c.event_id AS "eventId",
                 CAST(s.type AS text) AS "type", s.enabled AS "enabled"
          FROM event_connection c
          LEFT JOIN ticket t ON t.id = c.id
          LEFT JOIN access_code_connection a ON a.id = c.id
          LEFT JOIN event_notification_setting s ON s.event_connection_id = c.id
          WHERE c.user_id = :userId AND (t.id IS NOT NULL OR a.id IS NOT NULL)
          ORDER BY c.connected_at, c.id, s.type""",
      nativeQuery = true)
  List<EventSettingRow> findByUser(@Param("userId") UUID userId);

  /** Stores the choice, also when another request stores the same type at the same time. */
  @Modifying
  @Query(
      value =
          """
          INSERT INTO event_notification_setting (id, event_connection_id, type, enabled)
          VALUES (:id, :connectionId, CAST(:type AS notification_type), :enabled)
          ON CONFLICT (event_connection_id, type) DO UPDATE SET enabled = EXCLUDED.enabled""",
      nativeQuery = true)
  int upsert(
      @Param("id") UUID id,
      @Param("connectionId") UUID connectionId,
      @Param("type") String type,
      @Param("enabled") boolean enabled);
}
