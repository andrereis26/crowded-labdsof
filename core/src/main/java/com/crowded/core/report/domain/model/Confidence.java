package com.crowded.core.report.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * The confidence in a report, computed from the answers of other participants.
 *
 * @param score between 0 and 1
 */
public record Confidence(double score, ConfidenceLevel level, Instant computedAt) {

  public Confidence {
    Objects.requireNonNull(level, "level");
    Objects.requireNonNull(computedAt, "computedAt");
    if (score < 0 || score > 1) {
      throw new IllegalArgumentException("A confidence score is between 0 and 1");
    }
  }

  /** A report nobody answered yet: low. */
  static Confidence unconfirmed(Instant now) {
    return new Confidence(0, ConfidenceLevel.LOW, now);
  }
}
