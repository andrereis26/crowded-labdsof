package com.crowded.core.event.domain.model;

import com.crowded.core.report.domain.model.ConfidenceLevel;
import java.time.Instant;
import java.util.Objects;

/**
 * What participants report at an event, confirmed by others, shown as an estimate and never as
 * fact. It holds no description, which may contain personal data, and never who reported it.
 *
 * @param crowdLevel what was reported for the crowd; null for other categories
 * @param queuePoint the queue it is about; null for other categories
 * @param waitMinutes the waiting time reported; null when none
 * @param lastConfirmedAt when the latest answer came; null when nobody answered
 */
public record ParticipantEstimate(
    String categoryCode,
    CrowdLevel crowdLevel,
    String queuePoint,
    Integer waitMinutes,
    Instant reportedAt,
    int yes,
    int no,
    Instant lastConfirmedAt,
    ConfidenceLevel confidenceLevel) {

  public ParticipantEstimate {
    Objects.requireNonNull(categoryCode, "categoryCode");
    Objects.requireNonNull(reportedAt, "reportedAt");
    Objects.requireNonNull(confidenceLevel, "confidenceLevel");
  }

  /** When it was last updated: the latest answer, or the report when nobody answered. */
  public Instant lastUpdatedAt() {
    return lastConfirmedAt == null ? reportedAt : lastConfirmedAt;
  }

  /** The estimate as information from participants, to judge how fresh it is. */
  public Provenance provenance() {
    return new Provenance(SourceType.PARTICIPANT_ESTIMATE, "Participantes", lastUpdatedAt(), false);
  }
}
