package com.crowded.core.report.domain.model;

import com.crowded.core.event.domain.model.Coordinates;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.model.ReportCategory;
import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.NotFoundException;
import com.crowded.core.shared.domain.exception.RuleViolationException;
import com.crowded.core.user.domain.model.User;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * What a participant saw at an event. Who reported it is kept for their history, until they delete
 * their account, but never shown to anyone else.
 */
public final class Report {

  private static final String CROWD_LEVEL = "CROWD_LEVEL";
  private static final String QUEUE_LENGTH = "QUEUE_LENGTH";

  /** How long after a report other participants are still asked about it. */
  public static final Duration PROMPT_WINDOW = Duration.ofMinutes(30);

  private final UUID id;
  private final UUID eventId;
  private UUID reporterId;
  private final String categoryCode;
  private final ReportDetail detail;
  private ReportDescription description;
  private final Instant reportedAt;
  private final boolean locationVerified;
  private Confidence confidence;
  private UUID incidentId;

  private Report(
      UUID id,
      UUID eventId,
      UUID reporterId,
      String categoryCode,
      ReportDetail detail,
      ReportDescription description,
      Instant reportedAt,
      boolean locationVerified,
      Confidence confidence,
      UUID incidentId) {
    this.id = Objects.requireNonNull(id, "id");
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.reporterId = reporterId;
    this.categoryCode = Objects.requireNonNull(categoryCode, "categoryCode");
    this.detail = Objects.requireNonNull(detail, "detail");
    this.description = description;
    this.reportedAt = Objects.requireNonNull(reportedAt, "reportedAt");
    this.locationVerified = locationVerified;
    this.confidence = Objects.requireNonNull(confidence, "confidence");
    this.incidentId = incidentId;
  }

  /**
   * A report of {@code category} at {@code event}. A category that is not personal is accepted only
   * from near the venue; the location is rounded to an approximate one, checked here and never
   * kept.
   *
   * @param location where the participant is; null when they did not share it, ignored for a
   *     personal category
   * @throws RuleViolationException when the detail does not fit the category, or a category that
   *     needs the location comes without it
   * @throws com.crowded.core.shared.domain.exception.NotAllowedException when they are not near the
   *     venue
   * @throws com.crowded.core.shared.domain.exception.ConflictException when the event is cancelled
   *     or ended
   */
  public static Report submit(
      Event event,
      ReportCategory category,
      UUID reporterId,
      ReportDetail detail,
      ReportDescription description,
      Coordinates location,
      Instant now) {
    event.checkAcceptsReports();
    checkDetail(event, category.code(), detail);
    boolean nearVenue = false;
    if (!category.personal()) {
      if (location == null) {
        throw new RuleViolationException(
            "LOCATION_REQUIRED",
            "Share your location to report this: it only checks that you are at the event.");
      }
      event.checkIsNear(location.approximate());
      nearVenue = true;
    }
    return new Report(
        UUID.randomUUID(),
        event.getId(),
        Objects.requireNonNull(reporterId, "reporterId"),
        category.code(),
        detail,
        description,
        now,
        nearVenue,
        Confidence.unconfirmed(now),
        null);
  }

  /**
   * A stored report, as it was saved.
   *
   * @param reporterId null once the reporter's account is deleted
   * @param incidentId the incident it was grouped into; null while it is in none
   */
  public static Report restore(
      UUID id,
      UUID eventId,
      UUID reporterId,
      String categoryCode,
      ReportDetail detail,
      ReportDescription description,
      Instant reportedAt,
      boolean locationVerified,
      Confidence confidence,
      UUID incidentId) {
    return new Report(
        id,
        eventId,
        reporterId,
        categoryCode,
        detail,
        description,
        reportedAt,
        locationVerified,
        confidence,
        incidentId);
  }

  private static void checkDetail(Event event, String category, ReportDetail detail) {
    boolean crowd = category.equals(CROWD_LEVEL);
    boolean queue = category.equals(QUEUE_LENGTH);
    if (crowd && detail.crowdLevel() == null) {
      throw new RuleViolationException("CROWD_LEVEL_REQUIRED", "Choose how crowded it is.");
    }
    if (queue && detail.queuePoint() == null) {
      throw new RuleViolationException("QUEUE_POINT_REQUIRED", "Choose the queue you mean.");
    }
    if (!crowd && detail.crowdLevel() != null
        || !queue && (detail.queuePoint() != null || detail.waitMinutes() != null)) {
      throw new RuleViolationException(
          "DETAIL_NOT_APPLICABLE", "That detail does not belong to this category.");
    }
    if (queue) {
      event.checkHasQueuePoint(detail.queuePoint());
    }
  }

  /**
   * Groups this report into {@code incident}, with others that describe the same problem.
   *
   * @throws ConflictException when it is already in an incident, or that one is resolved
   * @throws IllegalArgumentException when the incident is of another event
   */
  public void join(Incident incident) {
    if (!eventId.equals(incident.getEventId())) {
      throw new IllegalArgumentException("Not an incident of the event of " + this);
    }
    if (incidentId != null) {
      throw new ConflictException("ALREADY_GROUPED", "This report is already in an incident.");
    }
    if (!incident.acceptsReports()) {
      throw new ConflictException(
          "INCIDENT_ALREADY_RESOLVED", "This incident was already resolved.");
    }
    incidentId = incident.getId();
  }

  /** Moves this report to the incident split off from its own ({@link Incident#splitOff}). */
  void moveTo(Incident separate) {
    incidentId = separate.getId();
  }

  /**
   * How many more participants to ask to confirm this report at {@code now}, given the {@code
   * answers} it has: none unless its category asks for confirmations at {@code event}, the event is
   * taking place and the report is at most {@link #PROMPT_WINDOW} old.
   */
  public int promptsNeeded(Event event, int answers, Instant now) {
    boolean open =
        event.getConfirmations().promptsFor(categoryCode)
            && event.isTakingPlaceAt(now)
            && !now.isAfter(reportedAt.plus(PROMPT_WINDOW));
    return open ? event.getConfirmations().rules().promptsToSend(answers) : 0;
  }

  /**
   * The answer of {@code userId} about this report, given at {@code location}, which is rounded to
   * an approximate one, checked and never kept.
   *
   * @param asked whether the participant was asked to confirm this report
   * @param answeredBefore whether they already answered it
   * @throws NotAllowedException when they sent the report, were not asked or are not near the venue
   * @throws ConflictException when they already answered, or the event is cancelled or ended
   * @throws RuleViolationException when the location is missing
   */
  public Confirmation confirm(
      Event event,
      UUID userId,
      boolean asked,
      boolean answeredBefore,
      ConfirmationAnswer answer,
      Coordinates location,
      Instant now) {
    if (userId.equals(reporterId)) {
      throw new NotAllowedException("OWN_REPORT", "You cannot confirm your own report.");
    }
    if (!asked) {
      throw new NotAllowedException("NOT_ASKED", "You were not asked to confirm this report.");
    }
    if (answeredBefore) {
      throw new ConflictException("ALREADY_ANSWERED", "You already answered about this report.");
    }
    event.checkAcceptsReports();
    if (location == null) {
      throw new RuleViolationException(
          "LOCATION_REQUIRED",
          "Share your location to answer: it only checks that you are at the event.");
    }
    event.checkIsNear(location.approximate());
    return Confirmation.answeredNearVenue(id, userId, answer, now);
  }

  /**
   * Marks this report as helpful at {@code now}, for its reporter only.
   *
   * @param incident the incident it was grouped into; null when it is in none
   * @param reachedUsers how many people the alerts about that incident reached; null for none
   * @param recognizedBefore whether it was already marked as helpful
   * @throws ConflictException when it was already marked as helpful
   * @throws IllegalArgumentException when {@code incident} is not the one it was grouped into
   */
  public Recognition markHelpful(
      Incident incident, Integer reachedUsers, boolean recognizedBefore, Instant now) {
    if (recognizedBefore) {
      throw new ConflictException(
          "ALREADY_RECOGNIZED", "This report was already marked as helpful.");
    }
    UUID given = incident == null ? null : incident.getId();
    if (!Objects.equals(given, incidentId)) {
      throw new IllegalArgumentException("Not the incident of " + this);
    }
    return Recognition.granted(id, incident != null && incident.isResolved(), reachedUsers, now);
  }

  /**
   * Forgets who sent this report, whose account is being deleted. The text of a personal category
   * goes too: it is about the reporter, such as how to return what they lost.
   *
   * @throws IllegalArgumentException when {@code category} is not the report's
   */
  public void anonymize(ReportCategory category) {
    if (!category.code().equals(categoryCode)) {
      throw new IllegalArgumentException("Not the category of " + this);
    }
    reporterId = null;
    if (category.personal()) {
      description = null;
    }
  }

  /**
   * Whether other participants confirmed this report: its category asks them to at {@code event}
   * and the confidence is high. Its reporter sees this; the score itself stays with the
   * organization.
   */
  public boolean isConfirmedAt(Event event) {
    return confidenceLevelAt(event) == ConfidenceLevel.HIGH;
  }

  /**
   * Lets through who may see this report's photo: the participant who sent it, or an active member
   * of the organization of {@code event}. Anyone else is told there is no such photo.
   *
   * @throws NotFoundException otherwise
   */
  public void checkPhotoCanBeSeenBy(User user, Event event) {
    boolean reporter = user.getId().equals(reporterId);
    boolean organizer = event.getId().equals(eventId) && user.isMemberOf(event.getOrganizationId());
    if (!reporter && !organizer) {
      throw new NotFoundException("REPORT_PHOTO_NOT_FOUND", "There is no such photo.");
    }
  }

  /**
   * Works the confidence out again at {@code now} from the answers it has, which also makes it
   * decay.
   *
   * @param highAnswers how many net "Yes" answers make the confidence high
   * @return whether the level changed
   */
  public boolean rescore(
      ConfidenceRules rules, ConfirmationTally tally, int highAnswers, Instant now) {
    ConfidenceLevel before = confidence.level();
    confidence = Confidence.compute(rules, tally, highAnswers, reportedAt, now);
    return before != confidence.level();
  }

  /**
   * The confidence the organization sees: only when the report's category asks other participants
   * of {@code event} to confirm it, so a report nobody was asked about shows none.
   *
   * @return null when the category is not confirmed at the event
   */
  public ConfidenceLevel confidenceLevelAt(Event event) {
    return event.getConfirmations().promptsFor(categoryCode) ? confidence.level() : null;
  }

  public UUID getId() {
    return id;
  }

  public UUID getEventId() {
    return eventId;
  }

  /** Null once the reporter's account is deleted. */
  public UUID getReporterId() {
    return reporterId;
  }

  public String getCategoryCode() {
    return categoryCode;
  }

  public ReportDetail getDetail() {
    return detail;
  }

  /** Null when nothing was written, or what was written went with the reporter's account. */
  public ReportDescription getDescription() {
    return description;
  }

  public Instant getReportedAt() {
    return reportedAt;
  }

  /** Whether the participant was near the venue when they reported. */
  public boolean isLocationVerified() {
    return locationVerified;
  }

  public Confidence getConfidence() {
    return confidence;
  }

  /** Null while the report is in no incident. */
  public UUID getIncidentId() {
    return incidentId;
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
    return "Report[" + id + ", " + categoryCode + "]";
  }
}
