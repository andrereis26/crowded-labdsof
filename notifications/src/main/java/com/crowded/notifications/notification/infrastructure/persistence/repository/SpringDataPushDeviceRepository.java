package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.infrastructure.persistence.entity.PushDeviceEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Spring Data access to {@code push_device}. */
interface SpringDataPushDeviceRepository extends Repository<PushDeviceEntity, UUID> {

  /**
   * Inserts {@code d}, or moves the device with its token to {@code d}'s participant, also when the
   * app registers the same token twice at once.
   */
  @Modifying
  @Query(
      value =
          """
          INSERT INTO push_device (id, user_id, token, platform, registered_at)
          VALUES (
            :#{#d.id}, :#{#d.userId}, :#{#d.token}, CAST(:#{#d.platform.name()} AS device_platform),
            :#{#d.registeredAt})
          ON CONFLICT (token) DO UPDATE
          SET user_id = EXCLUDED.user_id, platform = EXCLUDED.platform,
              registered_at = EXCLUDED.registered_at""",
      nativeQuery = true)
  int upsert(@Param("d") PushDeviceEntity d);

  Optional<PushDeviceEntity> findById(UUID id);

  Optional<PushDeviceEntity> findByToken(String token);

  List<PushDeviceEntity> findByUserId(UUID userId);

  @Modifying
  @Query(value = "DELETE FROM push_device WHERE id = :id", nativeQuery = true)
  int deleteDevice(@Param("id") UUID id);
}
