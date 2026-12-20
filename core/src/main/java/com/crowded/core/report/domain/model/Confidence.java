package com.crowded.core.report.domain.model;

import java.time.Duration;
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

  /**
   * The confidence of a report at {@code now}: each "Yes" raises it and each "No" lowers it, up to
   * {@code highAnswers} net answers for the top, and it decays from the latest answer, or from the
   * report when nobody answered.
   */
  static Confidence compute(
      ConfidenceRules rules,
      ConfirmationTally tally,
      int highAnswers,
      Instant reportedAt,
      Instant now) {
    double net = Math.max(0, tally.yes() - tally.no());
    double base = Math.min(1.0, net / highAnswers);
    Instant since = tally.lastAnsweredAt() == null ? reportedAt : tally.lastAnsweredAt();
    double score = rules.decay(base, Duration.between(since, now));
    return new Confidence(score, rules.levelOf(score), now);
  }

  /** A report nobody answered yet: low. */
  static Confidence unconfirmed(Instant now) {
    return new Confidence(0, ConfidenceLevel.LOW, now);
  }
}
