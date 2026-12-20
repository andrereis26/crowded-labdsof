package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.infrastructure.persistence.entity.EventEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Spring Data access to Core's {@code incident}. */
interface SpringDataIncidentRepository extends Repository<EventEntity, UUID> {

  @Query(
      value =
          """
          SELECT id AS "id", event_id AS "eventId", CAST(status AS text) AS "status"
          FROM incident WHERE id = :id""",
      nativeQuery = true)
  Optional<IncidentRow> findIncidentById(@Param("id") UUID id);
}
