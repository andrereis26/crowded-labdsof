package com.crowded.core.event.infrastructure.persistence.repository;

import com.crowded.core.event.domain.model.EventSurvey;
import com.crowded.core.event.domain.repository.EventSurveyRepository;
import com.crowded.core.event.infrastructure.persistence.mapper.EventSurveyPersistenceMapper;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

/** {@link EventSurveyRepository} on PostgreSQL. */
@Repository
class EventSurveyRepositoryAdapter implements EventSurveyRepository {

  private final SpringDataEventSurveyRepository surveys;
  private final EventSurveyPersistenceMapper mapper;

  EventSurveyRepositoryAdapter(
      SpringDataEventSurveyRepository surveys, EventSurveyPersistenceMapper mapper) {
    this.surveys = surveys;
    this.mapper = mapper;
  }

  @Override
  public void save(EventSurvey survey) {
    surveys.save(mapper.toEntity(survey));
  }

  @Override
  public Optional<EventSurvey> findById(UUID surveyId) {
    return surveys.findById(surveyId).map(mapper::toDomain);
  }

  @Override
  public List<EventSurvey> findByEvent(UUID eventId) {
    return surveys.findByEventIdOrderByPublishedAtDesc(eventId).stream()
        .map(mapper::toDomain)
        .toList();
  }
}
