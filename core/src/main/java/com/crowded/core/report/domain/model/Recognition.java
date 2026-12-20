package com.crowded.core.report.domain.model;

import com.crowded.core.shared.domain.exception.RuleViolationException;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The organization marked a report as helpful. Only its reporter sees it: there are no points,
 * rankings or public counters.
 */
public final class Recognition {

  private final UUID id;
  private final UUID reportId;
  private final RecognitionImpact impact;
  private final Integer reachedUsers;
  private final Instant grantedAt;

  private Recognition(
      UUID id, UUID reportId, RecognitionImpact impact, Integer reachedUsers, Instant grantedAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.reportId = Objects.requireNonNull(reportId, "reportId");
    this.impact = Objects.requireNonNull(impact, "impact");
    if (reachedUsers != null && reachedUsers < 0) {
      throw new RuleViolationException(
          "REACHED_USERS_INVALID", "The people an alert reached cannot be negative.");
    }
    this.reachedUsers = reachedUsers;
    this.grantedAt = Objects.requireNonNull(grantedAt, "grantedAt");
  }

  /**
   * The recognition of {@code reportId}: its incident resolved, else an alert sent about it, else
   * just helpful. Only {@link Report#markHelpful} checks and creates one.
   */
  static Recognition granted(
      UUID reportId, boolean incidentResolved, Integer reachedUsers, Instant now) {
    RecognitionImpact impact;
    if (incidentResolved) {
      impact = RecognitionImpact.INCIDENT_RESOLVED;
    } else if (reachedUsers != null && reachedUsers > 0) {
      impact = RecognitionImpact.ALERT_SENT;
    } else {
      impact = RecognitionImpact.HELPFUL;
    }
    return new Recognition(UUID.randomUUID(), reportId, impact, reachedUsers, now);
  }

  /**
   * A stored recognition, as it was saved.
   *
   * @param reachedUsers null when no alert was sent about the report's incident
   */
  public static Recognition restore(
      UUID id, UUID reportId, RecognitionImpact impact, Integer reachedUsers, Instant grantedAt) {
    return new Recognition(id, reportId, impact, reachedUsers, grantedAt);
  }

  public UUID getId() {
    return id;
  }

  public UUID getReportId() {
    return reportId;
  }

  public RecognitionImpact getImpact() {
    return impact;
  }

  /** How many people the alerts about the report's incident reached; null when none was sent. */
  public Integer getReachedUsers() {
    return reachedUsers;
  }

  public Instant getGrantedAt() {
    return grantedAt;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Recognition recognition && id.equals(recognition.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "Recognition[" + id + ", " + impact + "]";
  }
}
