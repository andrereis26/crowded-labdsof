package com.crowded.core.report.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One participant's answer about a report. Who answered is kept, until they delete their account,
 * only so each participant answers once; it is never shown to anyone.
 */
public final class Confirmation {

  private final UUID id;
  private final UUID reportId;
  private final UUID userId;
  private final ConfirmationAnswer answer;
  private final Instant answeredAt;
  private final boolean locationVerified;

  private Confirmation(
      UUID id,
      UUID reportId,
      UUID userId,
      ConfirmationAnswer answer,
      Instant answeredAt,
      boolean locationVerified) {
    this.id = Objects.requireNonNull(id, "id");
    this.reportId = Objects.requireNonNull(reportId, "reportId");
    this.userId = userId;
    this.answer = Objects.requireNonNull(answer, "answer");
    this.answeredAt = Objects.requireNonNull(answeredAt, "answeredAt");
    this.locationVerified = locationVerified;
  }

  /** A new answer, given near the venue; only {@link Report#confirm} checks and creates one. */
  static Confirmation answeredNearVenue(
      UUID reportId, UUID userId, ConfirmationAnswer answer, Instant now) {
    return new Confirmation(
        UUID.randomUUID(), reportId, Objects.requireNonNull(userId, "userId"), answer, now, true);
  }

  /** A stored answer, as it was saved; {@code userId} is null once that account is deleted. */
  public static Confirmation restore(
      UUID id,
      UUID reportId,
      UUID userId,
      ConfirmationAnswer answer,
      Instant answeredAt,
      boolean locationVerified) {
    return new Confirmation(id, reportId, userId, answer, answeredAt, locationVerified);
  }

  public UUID getId() {
    return id;
  }

  public UUID getReportId() {
    return reportId;
  }

  /** Null once the participant's account is deleted. */
  public UUID getUserId() {
    return userId;
  }

  public ConfirmationAnswer getAnswer() {
    return answer;
  }

  public Instant getAnsweredAt() {
    return answeredAt;
  }

  /** Whether the participant was near the venue when they answered. */
  public boolean isLocationVerified() {
    return locationVerified;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Confirmation confirmation && id.equals(confirmation.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "Confirmation[" + id + "]";
  }
}
