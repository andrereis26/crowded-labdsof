package com.crowded.jobs.report.domain.model;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/** Reports that are already one incident, or one report that is in none yet. */
public record ReportGroup(List<Report> reports) {

  public ReportGroup {
    reports = List.copyOf(reports);
    if (reports.isEmpty()) {
      throw new IllegalArgumentException("A group has at least one report");
    }
  }

  /** The {@code reports} by the incident they are in, in the order each one first appears. */
  public static List<ReportGroup> of(List<Report> reports) {
    Map<UUID, List<Report>> byIncident = new LinkedHashMap<>();
    for (Report report : reports) {
      UUID key = report.isGrouped() ? report.getIncidentId() : report.getId();
      byIncident.computeIfAbsent(key, _ -> new ArrayList<>()).add(report);
    }
    return byIncident.values().stream().map(ReportGroup::new).toList();
  }

  /** Whether the rules without AI put {@code report} with any of these. */
  public boolean isAlike(Report report, Duration window) {
    return reports.stream().anyMatch(own -> own.isAlike(report, window));
  }

  /** The ids of these reports and of {@code joining}. */
  List<UUID> idsWith(Report joining) {
    return Stream.concat(reports.stream(), Stream.of(joining)).map(Report::getId).toList();
  }
}
