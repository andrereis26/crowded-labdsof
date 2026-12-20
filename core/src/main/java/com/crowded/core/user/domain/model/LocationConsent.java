package com.crowded.core.user.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * A participant's answer to the location request: whether they let Crowded check, at the moment
 * they report or answer, that they are at the event (SR-009), and when they said so.
 */
public record LocationConsent(boolean granted, Instant changedAt) {

  public LocationConsent {
    Objects.requireNonNull(changedAt, "changedAt");
  }
}
