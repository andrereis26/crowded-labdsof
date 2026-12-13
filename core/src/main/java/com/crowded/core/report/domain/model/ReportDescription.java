package com.crowded.core.report.domain.model;

import com.crowded.core.shared.domain.exception.RuleViolationException;

/** What the participant wrote about what they see, optional. */
public record ReportDescription(String text) {

  /** The longest description accepted. */
  public static final int MAX_LENGTH = 500;

  public ReportDescription {
    text = text.strip();
    if (text.length() > MAX_LENGTH) {
      throw new RuleViolationException(
          "DESCRIPTION_TOO_LONG",
          "The description can have at most " + MAX_LENGTH + " characters.");
    }
  }

  /** The description of {@code text}, or null when there is nothing written. */
  public static ReportDescription ofNullable(String text) {
    return text == null || text.isBlank() ? null : new ReportDescription(text);
  }
}
