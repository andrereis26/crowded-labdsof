package com.crowded.core.report.application.dto;

import java.util.List;
import java.util.UUID;

/**
 * Reports that belong in one incident.
 *
 * @param summary the AI's summary of them; null when they were grouped by rules or are alone
 */
public record GroupedReports(List<UUID> reportIds, String summary) {

  public GroupedReports {
    reportIds = List.copyOf(reportIds);
  }
}
