package com.crowded.jobs.report.domain.model;

import com.crowded.jobs.report.domain.exception.InvalidAiAnswerException;
import java.util.Objects;

/**
 * The AI's answer that a report describes the same problem as a group.
 *
 * @param summary its summary of them all, in one line, stripped
 */
public record SimilarReports(ReportGroup group, String summary) {

  /** The longest summary kept; Core accepts up to 200 characters. */
  public static final int MAX_SUMMARY = 160;

  /**
   * @throws InvalidAiAnswerException when the summary is missing, blank or too long
   */
  public SimilarReports {
    Objects.requireNonNull(group, "group");
    summary = summary == null ? "" : summary.replaceAll("\\s+", " ").strip();
    if (summary.isEmpty() || summary.length() > MAX_SUMMARY) {
      throw new InvalidAiAnswerException("The summary is missing or too long");
    }
  }
}
