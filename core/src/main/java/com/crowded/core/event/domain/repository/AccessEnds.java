package com.crowded.core.event.domain.repository;

import java.util.UUID;

/**
 * Tells every instance of Core that a participant is no longer connected to an event, once the
 * current transaction commits: each one ends the live streams of the event that it holds for them.
 */
public interface AccessEnds {

  /** Announces that {@code userId} lost access to {@code eventId}; after the commit when open. */
  void announce(UUID userId, UUID eventId);
}
