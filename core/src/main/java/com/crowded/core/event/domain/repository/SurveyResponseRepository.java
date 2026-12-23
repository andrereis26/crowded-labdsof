package com.crowded.core.event.domain.repository;

import com.crowded.core.event.domain.model.SurveyResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Participants' answers to surveys, one per participant and survey. */
public interface SurveyResponseRepository {

  /** Stores {@code response}, replacing the participant's earlier answer to the same survey. */
  void save(SurveyResponse response);

  /** {@code userId}'s answer to each survey of {@code eventId} they answered, by survey. */
  Map<UUID, String> findAnswersOf(UUID userId, UUID eventId);

  /** Every answer to the surveys of {@code eventId}, by survey, the newest first. */
  Map<UUID, List<String>> findAnswersByEvent(UUID eventId);
}
