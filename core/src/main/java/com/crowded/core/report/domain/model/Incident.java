package com.crowded.core.report.domain.model;

import com.crowded.core.event.domain.model.ReportCategory;
import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.RuleViolationException;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * One problem at an event, as one or more participants reported it. The organization acknowledges
 * it, then resolves it; it never goes back to open.
 */
public final class Incident {

  private final UUID id;
  private final UUID eventId;
  private IncidentSummary summary;
  private IncidentStatus status;
  private GroupingMethod groupingMethod;
  private final Instant createdAt;
  private Instant resolvedAt;

  private Incident(
      UUID id,
      UUID eventId,
      IncidentSummary summary,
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

  /** A new incident at {@code eventId}, open and without reports yet. */
  public static Incident open(
      UUID eventId, IncidentSummary summary, GroupingMethod groupingMethod, Instant now) {
    return new Incident(
        UUID.randomUUID(), eventId, summary, IncidentStatus.OPEN, groupingMethod, now, null);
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
    return new Incident(
        id, eventId, new IncidentSummary(summary), status, groupingMethod, createdAt, resolvedAt);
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

  /** Whether similar reports may still join it: a resolved incident stays as it was resolved. */
  public boolean acceptsReports() {
    return !isResolved();
  }

  /**
   * Takes the AI's summary of its reports, now that it has more of them. Once the organization
   * acknowledged the incident, its text stays the one they acted on.
   */
  public void summarizeWithAi(IncidentSummary aiSummary) {
    if (status == IncidentStatus.OPEN) {
      summary = Objects.requireNonNull(aiSummary, "aiSummary");
      groupingMethod = GroupingMethod.AI_SIMILARITY;
    }
  }

  /**
   * Moves the {@code chosen} reports, wrongly grouped into this incident, to a new open one of
   * their own, described by the oldest of them.
   *
   * @param reports the reports of this incident, the oldest first
   * @param chosen the ids of those to move
   * @return the new incident, which the chosen reports are now in
   * @throws RuleViolationException when none is chosen, one is not in this incident, or none would
   *     stay
   * @throws ConflictException when this incident is resolved
   */
  public Incident splitOff(
      List<Report> reports, Collection<UUID> chosen, List<ReportCategory> categories, Instant now) {
    if (isResolved()) {
      throw new ConflictException(
          "INCIDENT_ALREADY_RESOLVED", "This incident was already resolved.");
    }
    Set<UUID> wanted = new HashSet<>(chosen);
    List<Report> moving =
        reports.stream()
            .filter(report -> id.equals(report.getIncidentId()) && wanted.contains(report.getId()))
            .toList();
    if (wanted.isEmpty()) {
      throw new RuleViolationException("REPORTS_REQUIRED", "Choose the reports to split out.");
    }
    if (moving.size() != wanted.size()) {
      throw new RuleViolationException(
          "REPORT_NOT_IN_INCIDENT", "A chosen report is not in this incident.");
    }
    if (moving.size() == reports.size()) {
      throw new RuleViolationException(
          "SPLIT_LEAVES_NO_REPORTS", "At least one report has to stay in the incident.");
    }
    Incident separate =
        open(
            eventId,
            IncidentSummary.describing(moving.getFirst(), categories),
            GroupingMethod.MANUAL_SPLIT,
            now);
    moving.forEach(report -> report.moveTo(separate));
    return separate;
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
    return summary.text();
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
