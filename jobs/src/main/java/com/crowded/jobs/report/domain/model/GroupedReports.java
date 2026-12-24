package com.crowded.jobs.report.domain.model;

import java.util.List;
import java.util.UUID;

/**
 * Reports that belong in one incident.
 *
 * @param summary the AI's summary; null without AI, and Core then describes the incident itself
 */
public record GroupedReports(List<UUID> reportIds, String summary) {

  public GroupedReports {
    reportIds = List.copyOf(reportIds);
  }
}
