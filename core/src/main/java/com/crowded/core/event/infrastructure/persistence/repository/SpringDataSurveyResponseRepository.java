package com.crowded.core.event.infrastructure.persistence.repository;

import com.crowded.core.event.infrastructure.persistence.entity.EventSurveyEntity;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Spring Data access to {@code survey_response}, which only these queries read and write. */
interface SpringDataSurveyResponseRepository extends Repository<EventSurveyEntity, UUID> {

  /**
   * Inserts the answer, or replaces the participant's earlier one, even when sent twice at once.
   */
  @Modifying
  @Query(
      value =
          """
          INSERT INTO survey_response (id, event_survey_id, user_id, answer, responded_at)
          VALUES (:id, :surveyId, :userId, :answer, :respondedAt)
          ON CONFLICT (event_survey_id, user_id)
          DO UPDATE SET answer = EXCLUDED.answer, responded_at = EXCLUDED.responded_at""",
      nativeQuery = true)
  void upsert(
      @Param("id") UUID id,
      @Param("surveyId") UUID surveyId,
      @Param("userId") UUID userId,
      @Param("answer") String answer,
      @Param("respondedAt") Instant respondedAt);

  @Query(
      value =
          """
          SELECT r.event_survey_id AS "surveyId", r.answer AS "answer"
          FROM survey_response r JOIN event_survey s ON s.id = r.event_survey_id
          WHERE s.event_id = :eventId AND r.user_id = :userId""",
      nativeQuery = true)
  List<SurveyAnswerRow> findAnswersOf(@Param("userId") UUID userId, @Param("eventId") UUID eventId);

  @Query(
      value =
          """
          SELECT r.event_survey_id AS "surveyId", r.answer AS "answer"
          FROM survey_response r JOIN event_survey s ON s.id = r.event_survey_id
          WHERE s.event_id = :eventId
          ORDER BY r.responded_at DESC""",
      nativeQuery = true)
  List<SurveyAnswerRow> findAnswersByEvent(@Param("eventId") UUID eventId);
}
