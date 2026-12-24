package com.crowded.jobs.report.domain.model;

import java.util.List;
import java.util.UUID;

/**
 * Tells Core which reports of an event belong together (API Outline, Messages). It carries the
 * result and not only ids, because Jobs does not store it.
 *
 * @param messageId the id of the message about the report behind it, the same on every redelivery
 */
public record ReportsGrouped(
    UUID messageId, UUID eventId, GroupingMethod groupingMethod, List<GroupedReports> groups) {

  /** Routing key on the {@code crowded.events} exchange. */
  public static final String ROUTING_KEY = "reports.grouped";

  public ReportsGrouped {
    groups = List.copyOf(groups);
  }

  /** {@code report} is like no other, so it is an incident of its own. */
  public static ReportsGrouped alone(UUID messageId, Report report) {
    return of(
        messageId, report, GroupingMethod.CATEGORY_TIME_WINDOW, List.of(report.getId()), null);
  }

  /** The rules put {@code report} with {@code group}. */
  public static ReportsGrouped byRules(UUID messageId, Report report, ReportGroup group) {
    return of(messageId, report, GroupingMethod.CATEGORY_TIME_WINDOW, group.idsWith(report), null);
  }

  /** The AI found {@code report} similar to a group. */
  public static ReportsGrouped byAi(UUID messageId, Report report, SimilarReports similar) {
    return of(
        messageId,
        report,
        GroupingMethod.AI_SIMILARITY,
        similar.group().idsWith(report),
        similar.summary());
  }

  private static ReportsGrouped of(
      UUID messageId, Report report, GroupingMethod method, List<UUID> reportIds, String summary) {
    return new ReportsGrouped(
        messageId, report.getEventId(), method, List.of(new GroupedReports(reportIds, summary)));
  }
}
