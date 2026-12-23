package com.crowded.core.event.domain.model;

import com.crowded.core.shared.domain.exception.RuleViolationException;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The answers a participant chooses from, in the organization's order: each stripped, short and
 * different from the others, whatever their case.
 *
 * @param labels empty for a survey answered in free text
 */
public record SurveyOptions(List<String> labels) {

  /** The longest option, in characters. */
  public static final int MAX_LENGTH = 80;

  /** No options: participants answer in free text. */
  public static final SurveyOptions NONE = new SurveyOptions(List.of());

  /**
   * @throws RuleViolationException when an option is blank, too long or repeated
   */
  public SurveyOptions {
    labels =
        labels == null
            ? List.of()
            : List.copyOf(labels.stream().map(SurveyOptions::label).toList());
    Set<String> seen = new HashSet<>();
    for (String label : labels) {
      if (!seen.add(label.toLowerCase(Locale.ROOT))) {
        throw new RuleViolationException(
            "SURVEY_OPTION_REPEATED", "The option " + label + " appears more than once.");
      }
    }
  }

  /** Whether {@code answer} is one of the options, exactly as written. */
  public boolean includes(String answer) {
    return labels.contains(answer);
  }

  private static String label(String label) {
    String stripped = label == null ? "" : label.strip();
    if (stripped.isEmpty() || stripped.length() > MAX_LENGTH) {
      throw new RuleViolationException(
          "SURVEY_OPTION_INVALID", "Each option has 1 to " + MAX_LENGTH + " characters.");
    }
    return stripped;
  }
}
