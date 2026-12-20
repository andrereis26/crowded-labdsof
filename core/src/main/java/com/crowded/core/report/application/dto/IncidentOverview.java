package com.crowded.core.report.application.dto;

import com.crowded.core.report.domain.model.GroupingMethod;
import com.crowded.core.report.domain.model.IncidentStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** An incident with the reports grouped into it, the oldest first. */
public record IncidentOverview(
    UUID id,
    String summary,
    IncidentStatus status,
    GroupingMethod groupingMethod,
    Instant createdAt,
    List<IncidentReport> reports) {

  public IncidentOverview {
    reports = List.copyOf(reports);
  }
}
