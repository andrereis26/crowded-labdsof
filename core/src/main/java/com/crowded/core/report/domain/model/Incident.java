package com.crowded.core.report.domain.model;

import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.RuleViolationException;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One problem at an event, as one or more participants reported it. The organization acknowledges
 * it, then resolves it; it never goes back to open.
 */
public final class Incident {

  private final UUID id;
  private final UUID eventId;
  private final String summary;
  private IncidentStatus status;
  private final GroupingMethod groupingMethod;
  private final Instant createdAt;
  private Instant resolvedAt;

  private Incident(
      UUID id,
      UUID eventId,
      String summary,
      IncidentStatus status,
      GroupingMethod groupingMethod,
      Instant createdAt,
      Instant resolvedAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.summary = Objects.requireNonNull(summary, "summary");
    this.status = Objects.requireNonNull(status, "status");
    this.groupingMethod = Objects.requireNonNull(groupingMethod, "groupingMethod");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.resolvedAt = resolvedAt;
  }

  /**
   * A stored incident, as it was saved.
   *
   * @param resolvedAt null while it is not resolved, and for incidents resolved before this was
   *     kept
   */
  public static Incident restore(
      UUID id,
      UUID eventId,
      String summary,
      IncidentStatus status,
      GroupingMethod groupingMethod,
      Instant createdAt,
      Instant resolvedAt) {
    return new Incident(id, eventId, summary, status, groupingMethod, createdAt, resolvedAt);
  }

  /**
   * Acknowledges or resolves the incident at {@code now}, as the member chose. An open incident can
   * be resolved at once, without acknowledging it first.
   *
   * @throws RuleViolationException when {@code next} is open
   * @throws ConflictException when it is already acknowledged or resolved
   */
  public void moveTo(IncidentStatus next, Instant now) {
    switch (next) {
      case OPEN ->
          throw new RuleViolationException(
              "INCIDENT_STATUS_INVALID", "An incident can only be acknowledged or resolved.");
      case ACKNOWLEDGED -> {
        if (status != IncidentStatus.OPEN) {
          throw new ConflictException(
              "INCIDENT_NOT_OPEN", "This incident was already acknowledged or resolved.");
        }
      }
      case RESOLVED -> {
        if (status == IncidentStatus.RESOLVED) {
          throw new ConflictException(
              "INCIDENT_ALREADY_RESOLVED", "This incident was already resolved.");
        }
      }
    }
    status = next;
    if (next == IncidentStatus.RESOLVED) {
      resolvedAt = Objects.requireNonNull(now, "now");
    }
  }

  /** Whether the organization resolved it. */
  public boolean isResolved() {
    return status == IncidentStatus.RESOLVED;
  }

  /**
   * How long after {@code since}, such as when a participant reported it, the incident was
   * resolved.
   *
   * @return null while it is not resolved, or when when it was resolved is not known
   */
  public Duration resolvedAfter(Instant since) {
    if (resolvedAt == null) {
      return null;
    }
    Duration after = Duration.between(since, resolvedAt);
    return after.isNegative() ? Duration.ZERO : after;
  }

  public UUID getId() {
    return id;
  }

  public UUID getEventId() {
    return eventId;
  }

  public String getSummary() {
    return summary;
  }

  public IncidentStatus getStatus() {
    return status;
  }

  public GroupingMethod getGroupingMethod() {
    return groupingMethod;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  /** Null while it is not resolved. */
  public Instant getResolvedAt() {
    return resolvedAt;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Incident incident && id.equals(incident.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "Incident[" + id + ", " + status + "]";
  }
}
