package com.crowded.core.event.api.dto;

import java.time.Instant;

/** Response of {@code PUT /surveys/{surveyId}/response}: the answer as Core stored it. */
public record SurveyAnswerResponse(String answer, Instant respondedAt) {}
