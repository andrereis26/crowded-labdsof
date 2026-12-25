package com.crowded.core.event.domain.model;

import com.crowded.core.shared.domain.exception.RuleViolationException;
import java.util.Objects;

/**
 * The crowd level participants read on an event's page, with who gave it and when.
 *
 * @param headCount how many people are at the venue, to compare with its capacity; null when the
 *     organization gave only the level
 */
public record CrowdStatus(CrowdLevel level, Integer headCount, Provenance provenance) {

  /**
   * @throws RuleViolationException when the level is missing, or the head count is not between 0
   *     and {@value Capacity#MAX}
   */
  public CrowdStatus {
    if (level == null) {
      throw new RuleViolationException(
          "CROWD_LEVEL_REQUIRED", "Choose the crowd level: low, moderate, high or full.");
    }
    if (headCount != null && (headCount < 0 || headCount > Capacity.MAX)) {
      throw new RuleViolationException(
          "HEAD_COUNT_OUT_OF_RANGE",
          "The number of people must be between 0 and " + Capacity.MAX + ".");
    }
    Objects.requireNonNull(provenance, "provenance");
  }
}
