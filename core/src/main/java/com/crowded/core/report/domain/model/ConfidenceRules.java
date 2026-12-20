package com.crowded.core.report.domain.model;

import java.time.Duration;
import java.util.Objects;

/**
 * How the confidence of a report is turned into a level: the score drops by half each {@code
 * halfLife} after the last answer, and a score reaches Medium or High from its threshold.
 *
 * @param halfLife how long a score takes to halve
 * @param mediumFrom the lowest score of a Medium confidence, above 0
 * @param highFrom the lowest score of a High confidence, above {@code mediumFrom} and up to 1
 */
public record ConfidenceRules(Duration halfLife, double mediumFrom, double highFrom) {

  /** The rules documented in the API Outline. */
  public static final ConfidenceRules DEFAULT =
      new ConfidenceRules(Duration.ofMinutes(30), 0.34, 0.67);

  /**
   * @throws IllegalArgumentException when the half-life is not positive or the thresholds are not 0
   *     &lt; medium &lt; high &lt;= 1
   */
  public ConfidenceRules {
    Objects.requireNonNull(halfLife, "halfLife");
    if (halfLife.isZero() || halfLife.isNegative()) {
      throw new IllegalArgumentException("The half-life of a confidence must be positive");
    }
    if (mediumFrom <= 0 || highFrom <= mediumFrom || highFrom > 1) {
      throw new IllegalArgumentException("The confidence levels need 0 < medium < high <= 1");
    }
  }

  /** The level of a {@code score}. */
  ConfidenceLevel levelOf(double score) {
    if (score >= highFrom) {
      return ConfidenceLevel.HIGH;
    }
    return score >= mediumFrom ? ConfidenceLevel.MEDIUM : ConfidenceLevel.LOW;
  }

  /** {@code score} after {@code elapsed}: halved for each half-life. */
  double decay(double score, Duration elapsed) {
    if (elapsed.isNegative() || elapsed.isZero()) {
      return score;
    }
    return score * Math.pow(0.5, (double) elapsed.toMillis() / halfLife.toMillis());
  }
}
