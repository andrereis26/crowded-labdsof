package com.crowded.core.event.application.dto;

import java.util.UUID;

/**
 * Answer the survey, or change the answer, on behalf of {@code userId}.
 *
 * @param userId the signed-in user, from the token's subject
 * @param answer one of the survey's options, or an idea
 */
public record AnswerSurveyCommand(UUID surveyId, UUID userId, String answer) {}
