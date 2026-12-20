package com.crowded.core.report.domain.model;

import java.time.Instant;

/**
 * The answers about a report, counted.
 *
 * @param lastAnsweredAt when the latest one came; null when nobody answered
 */
public record ConfirmationTally(int yes, int no, Instant lastAnsweredAt) {

  public ConfirmationTally {
    if (yes < 0 || no < 0) {
      throw new IllegalArgumentException("A count of answers cannot be negative");
    }
  }
}
