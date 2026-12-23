package com.crowded.core.event.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A participant's answer to a survey: one per participant, which a new answer replaces. Only {@link
 * EventSurvey#answer} creates one. The organization sees it only within the survey's results, never
 * with who gave it.
 *
 * @param answer one of the survey's options, or the participant's idea
 */
public record SurveyResponse(UUID surveyId, UUID userId, String answer, Instant respondedAt) {

  public SurveyResponse {
    Objects.requireNonNull(surveyId, "surveyId");
    Objects.requireNonNull(userId, "userId");
    Objects.requireNonNull(answer, "answer");
    Objects.requireNonNull(respondedAt, "respondedAt");
  }
}
