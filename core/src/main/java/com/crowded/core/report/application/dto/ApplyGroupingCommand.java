package com.crowded.core.report.application.dto;

import com.crowded.core.report.domain.model.GroupingMethod;
import java.util.List;
import java.util.UUID;

/**
 * Jobs' {@code ReportsGrouped}: reports of an event that describe the same problem (API Outline,
 * Messages).
 */
public record ApplyGroupingCommand(
    UUID eventId, GroupingMethod groupingMethod, List<GroupedReports> groups) {

  public ApplyGroupingCommand {
    groups = List.copyOf(groups);
  }
}
