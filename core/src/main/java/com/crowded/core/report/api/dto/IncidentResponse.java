package com.crowded.core.report.api.dto;

import com.crowded.core.report.domain.model.GroupingMethod;
import com.crowded.core.report.domain.model.IncidentStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** An incident of {@code GET /events/{eventId}/incidents}, with its reports, the oldest first. */
public record IncidentResponse(
    UUID id,
    String summary,
    IncidentStatus status,
    GroupingMethod groupingMethod,
    Instant createdAt,
    List<IncidentReportResponse> reports) {

  public IncidentResponse {
    reports = List.copyOf(reports);
  }
}
