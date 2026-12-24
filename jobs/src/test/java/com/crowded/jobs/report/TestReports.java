package com.crowded.jobs.report;

import com.crowded.jobs.report.domain.model.Report;
import com.crowded.jobs.report.domain.model.ReportContent;
import java.time.Instant;
import java.util.UUID;

/** Stored reports of one event, for the tests. */
public final class TestReports {

  public static final UUID EVENT = UUID.randomUUID();
  public static final Instant NOW = Instant.parse("2026-12-12T21:00:00Z");

  private TestReports() {}

  /** A queue report at {@code point}, {@code minutesAgo} minutes before {@link #NOW}. */
  public static Report queue(String point, int minutesAgo, UUID incident) {
    return report(
        new ReportContent("QUEUE_LENGTH", false, null, point, 20, null), minutesAgo, incident);
  }

  /** A problem in the participant's words. */
  public static Report problem(String description, int minutesAgo, UUID incident) {
    return report(
        new ReportContent("ON_SITE_PROBLEM", false, null, null, null, description),
        minutesAgo,
        incident);
  }

  /** A lost item, which is personal. */
  public static Report lost(String description) {
    return report(
        new ReportContent("LOST_AND_FOUND", true, null, null, null, description), 0, null);
  }

  private static Report report(ReportContent content, int minutesAgo, UUID incident) {
    return Report.restore(
        UUID.randomUUID(), EVENT, incident, content, NOW.minusSeconds(minutesAgo * 60L));
  }
}
