package com.crowded.core.event.infrastructure.persistence.repository;

import com.crowded.core.event.infrastructure.persistence.entity.EventSurveyEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access to {@code event_survey}. */
interface SpringDataEventSurveyRepository extends JpaRepository<EventSurveyEntity, UUID> {

  List<EventSurveyEntity> findByEventIdOrderByPublishedAtDesc(UUID eventId);
}
