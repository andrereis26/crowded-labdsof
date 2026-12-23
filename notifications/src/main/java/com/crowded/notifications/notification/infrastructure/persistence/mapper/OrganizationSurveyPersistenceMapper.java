package com.crowded.notifications.notification.infrastructure.persistence.mapper;

import com.crowded.notifications.notification.domain.model.OrganizationSurvey;
import com.crowded.notifications.notification.infrastructure.persistence.repository.OrganizationSurveyRow;
import org.mapstruct.Mapper;

/** Maps the surveys read from Core's {@code event_survey}. */
@Mapper
public interface OrganizationSurveyPersistenceMapper {

  default OrganizationSurvey toDomain(OrganizationSurveyRow row) {
    return OrganizationSurvey.restore(row.getId(), row.getEventId(), row.getText());
  }
}
