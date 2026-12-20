package com.crowded.core.report.domain.model;

import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.RuleViolationException;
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

  private Incident(
      UUID id,
      UUID eventId,
      String summary,
      IncidentStatus status,
      GroupingMethod groupingMethod,
      Instant createdAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.summary = Objects.requireNonNull(summary, "summary");
    this.status = Objects.requireNonNull(status, "status");
    this.groupingMethod = Objects.requireNonNull(groupingMethod, "groupingMethod");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
  }

  /** A stored incident, as it was saved. */
  public static Incident restore(
      UUID id,
      UUID eventId,
      String summary,
      IncidentStatus status,
      GroupingMethod groupingMethod,
      Instant createdAt) {
    return new Incident(id, eventId, summary, status, groupingMethod, createdAt);
  }

  /**
   * Acknowledges or resolves the incident, as the member chose. An open incident can be resolved at
   * once, without acknowledging it first.
   *
   * @throws RuleViolationException when {@code next} is open
   * @throws ConflictException when it is already acknowledged or resolved
   */
  public void moveTo(IncidentStatus next) {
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
