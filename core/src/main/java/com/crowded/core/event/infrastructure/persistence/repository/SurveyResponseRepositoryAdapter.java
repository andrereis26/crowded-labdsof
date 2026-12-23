package com.crowded.core.event.infrastructure.persistence.repository;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toMap;

import com.crowded.core.event.domain.model.SurveyResponse;
import com.crowded.core.event.domain.repository.SurveyResponseRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Repository;

/** {@link SurveyResponseRepository} on PostgreSQL. */
@Repository
class SurveyResponseRepositoryAdapter implements SurveyResponseRepository {

  private final SpringDataSurveyResponseRepository responses;

  SurveyResponseRepositoryAdapter(SpringDataSurveyResponseRepository responses) {
    this.responses = responses;
  }

  @Override
  public void save(SurveyResponse response) {
    responses.upsert(
        UUID.randomUUID(),
        response.surveyId(),
        response.userId(),
        response.answer(),
        response.respondedAt());
  }

  @Override
  public Map<UUID, String> findAnswersOf(UUID userId, UUID eventId) {
    return responses.findAnswersOf(userId, eventId).stream()
        .collect(toMap(SurveyAnswerRow::getSurveyId, SurveyAnswerRow::getAnswer));
  }

  @Override
  public Map<UUID, List<String>> findAnswersByEvent(UUID eventId) {
    return responses.findAnswersByEvent(eventId).stream()
        .collect(
            groupingBy(
                SurveyAnswerRow::getSurveyId,
                LinkedHashMap::new,
                mapping(SurveyAnswerRow::getAnswer, toList())));
  }
}
