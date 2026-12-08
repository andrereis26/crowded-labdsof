package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.infrastructure.persistence.entity.UserNotificationSettingEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Spring Data access to {@code user_notification_setting}. */
interface SpringDataNotificationSettingsRepository
    extends Repository<UserNotificationSettingEntity, UUID> {

  List<UserNotificationSettingEntity> findByUserId(UUID userId);

  /** Stores the choice, also when another request stores the same type at the same time. */
  @Modifying
  @Query(
      value =
          """
          INSERT INTO user_notification_setting (id, user_id, type, enabled)
          VALUES (:id, :userId, CAST(:type AS notification_type), :enabled)
          ON CONFLICT (user_id, type) DO UPDATE SET enabled = EXCLUDED.enabled""",
      nativeQuery = true)
  int upsert(
      @Param("id") UUID id,
      @Param("userId") UUID userId,
      @Param("type") String type,
      @Param("enabled") boolean enabled);
}
