package com.crowded.jobs.report.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** A participant's report, as Core stored it. Jobs only reads it, and never who sent it. */
public final class Report {

  private final UUID id;
  private final UUID eventId;
  private final UUID incidentId;
  private final ReportContent content;
  private final Instant reportedAt;

  private Report(
      UUID id, UUID eventId, UUID incidentId, ReportContent content, Instant reportedAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.incidentId = incidentId;
    this.content = Objects.requireNonNull(content, "content");
    this.reportedAt = Objects.requireNonNull(reportedAt, "reportedAt");
  }

  /**
   * A stored report.
   *
   * @param incidentId the incident it is in; null while it is in none
   */
  public static Report restore(
      UUID id, UUID eventId, UUID incidentId, ReportContent content, Instant reportedAt) {
    return new Report(id, eventId, incidentId, content, reportedAt);
  }

  /** Whether it is already in an incident. */
  public boolean isGrouped() {
    return incidentId != null;
  }

  /**
   * Whether it can be compared with others: one of a personal category, such as a lost item, is
   * about its reporter only, so it stays alone and is never sent to the AI.
   */
  public boolean isComparable() {
    return !content.personal();
  }

  /**
   * Whether the rules without AI say both are the same problem: same category and place, at most
   * {@code window} apart.
   */
  public boolean isAlike(Report other, Duration window) {
    return isComparable()
        && content.sameKindAndPlaceAs(other.content)
        && Duration.between(reportedAt, other.reportedAt).abs().compareTo(window) <= 0;
  }

  public UUID getId() {
    return id;
  }

  public UUID getEventId() {
    return eventId;
  }

  /** Null while it is in no incident. */
  public UUID getIncidentId() {
    return incidentId;
  }

  public ReportContent getContent() {
    return content;
  }

  public Instant getReportedAt() {
    return reportedAt;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Report report && id.equals(report.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "Report[" + id + ", " + content.category() + "]";
  }
}
