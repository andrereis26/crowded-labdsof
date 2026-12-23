package com.crowded.core.event.domain.model;

import com.crowded.core.shared.domain.exception.RuleViolationException;

/**
 * What a survey asks participants, written by the organization and read on a phone.
 *
 * @param text stripped, never blank
 */
public record SurveyQuestion(String text) {

  /** The longest question, in characters. */
  public static final int MAX_LENGTH = 300;

  /**
   * @throws RuleViolationException when the text is missing, blank or too long
   */
  public SurveyQuestion {
    text = text == null ? "" : text.strip();
    if (text.isEmpty()) {
      throw new RuleViolationException("SURVEY_TEXT_REQUIRED", "Write the survey's question.");
    }
    if (text.length() > MAX_LENGTH) {
      throw new RuleViolationException(
          "SURVEY_TEXT_TOO_LONG", "The question has at most " + MAX_LENGTH + " characters.");
    }
  }
}
