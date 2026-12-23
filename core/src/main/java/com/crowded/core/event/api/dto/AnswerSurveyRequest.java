package com.crowded.core.event.api.dto;

import com.crowded.core.event.domain.model.EventSurvey;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code PUT /surveys/{surveyId}/response}.
 *
 * @param answer one of the survey's options, or the participant's idea
 */
public record AnswerSurveyRequest(
    @NotBlank @Size(max = EventSurvey.MAX_IDEA_LENGTH) String answer) {}
