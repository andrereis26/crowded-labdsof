package com.crowded.core.event.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * A problem participants reported at an event that the organization has not resolved yet. Its
 * summary comes from participants' reports, so it is untrusted text.
 *
 * @param summary never null
 * @param reportedAt when the incident was opened
 */
public record OpenIncident(String summary, Instant reportedAt) {

  public OpenIncident {
    Objects.requireNonNull(summary, "summary");
    Objects.requireNonNull(reportedAt, "reportedAt");
  }
}
