package com.crowded.core.report.domain.model;

import com.crowded.core.event.domain.model.ReportCategory;
import com.crowded.core.shared.domain.exception.RuleViolationException;
import java.util.List;

/**
 * What an incident is about, in one line, as its title in the backoffice.
 *
 * @param text stripped, never blank
 */
public record IncidentSummary(String text) {

  /** The longest summary, in characters. */
  public static final int MAX_LENGTH = 200;

  /** How much of a report's own words a summary quotes. */
  private static final int MAX_QUOTED = 120;

  /**
   * @throws RuleViolationException when the text is missing, blank or too long
   */
  public IncidentSummary {
    text = text == null ? "" : text.strip();
    if (text.isEmpty()) {
      throw new RuleViolationException("INCIDENT_SUMMARY_REQUIRED", "An incident needs a summary.");
    }
    if (text.length() > MAX_LENGTH) {
      throw new RuleViolationException(
          "INCIDENT_SUMMARY_TOO_LONG",
          "An incident's summary has at most " + MAX_LENGTH + " characters.");
    }
  }

  /**
   * The summary without AI, from {@code report}: the queue it is about, or what the participant
   * wrote, or its category. One of a personal category, such as a lost item, never quotes them.
   */
  public static IncidentSummary describing(Report report, List<ReportCategory> categories) {
    ReportCategory category =
        categories.stream()
            .filter(c -> c.code().equals(report.getCategoryCode()))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Unknown category of " + report));
    if (report.getDetail().queuePoint() != null) {
      return new IncidentSummary(category.name() + ": " + report.getDetail().queuePoint());
    }
    if (category.personal() || report.getDescription() == null) {
      return new IncidentSummary(category.name());
    }
    return new IncidentSummary(shortened(report.getDescription().text()));
  }

  private static String shortened(String words) {
    String line = words.replaceAll("\\s+", " ").strip();
    if (line.codePointCount(0, line.length()) <= MAX_QUOTED) {
      return line;
    }
    return line.substring(0, line.offsetByCodePoints(0, MAX_QUOTED - 1)).strip() + "…";
  }
}
