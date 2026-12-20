package com.crowded.core.report.domain.model;

/** What a report marked as helpful led to, as {@code recognition.impact} stores it. */
public enum RecognitionImpact {
  /** The incident it was grouped into was resolved. */
  INCIDENT_RESOLVED,
  /** The organization sent an alert about its incident. */
  ALERT_SENT,
  /** The organization found it helpful, with no outcome to show yet. */
  HELPFUL
}
