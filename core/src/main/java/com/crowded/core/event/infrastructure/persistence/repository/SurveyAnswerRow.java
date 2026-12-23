package com.crowded.core.event.infrastructure.persistence.repository;

import java.util.UUID;

/** A survey's id and one answer to it, read from {@code survey_response}. */
public interface SurveyAnswerRow {

  UUID getSurveyId();

  String getAnswer();
}
