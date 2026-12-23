package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.infrastructure.persistence.entity.EventEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Spring Data access to Core's {@code event_survey}. */
interface SpringDataOrganizationSurveyRepository extends Repository<EventEntity, UUID> {

  @Query(
      value =
          """
          SELECT id AS "id", event_id AS "eventId", text AS "text"
          FROM event_survey WHERE id = :id""",
      nativeQuery = true)
  Optional<OrganizationSurveyRow> findSurveyById(@Param("id") UUID id);
}
