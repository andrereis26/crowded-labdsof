package com.crowded.core.event.infrastructure.persistence.mapper;

import com.crowded.core.event.domain.model.EventSurvey;
import com.crowded.core.event.infrastructure.persistence.entity.EventSurveyEntity;
import org.mapstruct.Mapper;

/** Maps surveys to {@code event_survey} rows and back. */
@Mapper
public interface EventSurveyPersistenceMapper {

  EventSurveyEntity toEntity(EventSurvey survey);

  default EventSurvey toDomain(EventSurveyEntity entity) {
    return EventSurvey.restore(
        entity.getId(),
        entity.getEventId(),
        entity.getType(),
        entity.getText(),
        entity.getOptions(),
        entity.isUrgent(),
        entity.getPublishedAt(),
        entity.getClosesAt());
  }
}
