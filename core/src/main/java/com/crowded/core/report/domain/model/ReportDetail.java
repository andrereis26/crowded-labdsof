package com.crowded.core.report.domain.model;

import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.shared.domain.exception.RuleViolationException;

/**
 * What a report says beyond its category: the crowd level, or the queue point and how long people
 * wait there.
 *
 * @param crowdLevel only of a crowd level report; otherwise null
 * @param queuePoint only of a queue report, stripped; otherwise null
 * @param waitMinutes the wait seen in the queue, in whole minutes; null when not said
 */
public record ReportDetail(CrowdLevel crowdLevel, String queuePoint, Integer waitMinutes) {

  private static final int MAX_WAIT_MINUTES = 600;

  public ReportDetail {
    queuePoint = queuePoint == null || queuePoint.isBlank() ? null : queuePoint.strip();
    if (waitMinutes != null && (waitMinutes < 0 || waitMinutes > MAX_WAIT_MINUTES)) {
      throw new RuleViolationException(
          "WAIT_MINUTES_INVALID",
          "The wait must be between 0 and " + MAX_WAIT_MINUTES + " minutes.");
    }
  }
}
