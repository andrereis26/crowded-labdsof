package com.crowded.core.event.domain.model;

/** What a survey asks participants, as {@code survey_type} in the database. */
public enum SurveyType {
  /** Confirm a fact, such as "Is Gate B still closed?", with a few fixed answers. */
  CONFIRMATION,
  /** Choose one of the options the organization wrote. */
  CHOICE,
  /** Write an idea in free text. */
  IDEA;

  /** Whether participants answer with one of the survey's options rather than free text. */
  public boolean hasOptions() {
    return this != IDEA;
  }
}
