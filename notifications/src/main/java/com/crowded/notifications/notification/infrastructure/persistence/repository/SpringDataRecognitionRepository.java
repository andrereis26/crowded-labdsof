package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.infrastructure.persistence.entity.EventEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Spring Data access to Core's {@code recognition}, with its report and incident. */
interface SpringDataRecognitionRepository extends Repository<EventEntity, UUID> {

  @Query(
      value =
          """
          SELECT g.id AS "id", r.event_id AS "eventId", g.impact AS "impact",
                 g.reached_users AS "reachedUsers", r.reported_at AS "reportedAt",
                 i.resolved_at AS "resolvedAt"
          FROM recognition g
          JOIN report r ON r.id = g.report_id
          LEFT JOIN incident i ON i.id = r.incident_id
          WHERE g.id = :id""",
      nativeQuery = true)
  Optional<RecognitionRow> findRecognitionById(@Param("id") UUID id);
}
