package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.domain.model.OrganizationSurvey;
import com.crowded.notifications.notification.domain.repository.OrganizationSurveyRepository;
import com.crowded.notifications.notification.infrastructure.persistence.mapper.OrganizationSurveyPersistenceMapper;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** {@link OrganizationSurveyRepository} on Core's {@code event_survey} in PostgreSQL. */
@Repository
class OrganizationSurveyRepositoryAdapter implements OrganizationSurveyRepository {

  private final SpringDataOrganizationSurveyRepository surveys;
  private final OrganizationSurveyPersistenceMapper mapper;

  OrganizationSurveyRepositoryAdapter(
      SpringDataOrganizationSurveyRepository surveys, OrganizationSurveyPersistenceMapper mapper) {
    this.surveys = surveys;
    this.mapper = mapper;
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<OrganizationSurvey> findById(UUID surveyId) {
    return surveys.findSurveyById(surveyId).map(mapper::toDomain);
  }
}
