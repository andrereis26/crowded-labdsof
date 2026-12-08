package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.infrastructure.persistence.entity.PushDeliveryEntity;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Spring Data access to {@code push_delivery}. */
interface SpringDataPushDeliveryRepository extends Repository<PushDeliveryEntity, UUID> {

  PushDeliveryEntity save(PushDeliveryEntity delivery);

  /**
   * Stores the progress of {@code d}. A push removed meanwhile with its device stays removed.
   *
   * @return 1 when stored, 0 when it is gone
   */
  @Modifying
  @Query(
      value =
          """
          UPDATE push_delivery
          SET status = CAST(:#{#d.status.name()} AS push_delivery_status), attempts = :#{#d.attempts},
              next_attempt_at = :#{#d.nextAttemptAt}, sent_at = :#{#d.sentAt}
          WHERE id = :#{#d.id}""",
      nativeQuery = true)
  int update(@Param("d") PushDeliveryEntity d);

  /** Locks the due rows and skips those another instance holds, so each is sent once. */
  @Query(
      value =
          """
          SELECT * FROM push_delivery
          WHERE status = 'PENDING' AND next_attempt_at <= :now
          ORDER BY next_attempt_at
          LIMIT :limit
          FOR UPDATE SKIP LOCKED""",
      nativeQuery = true)
  List<PushDeliveryEntity> lockDue(@Param("now") Instant now, @Param("limit") int limit);
}
