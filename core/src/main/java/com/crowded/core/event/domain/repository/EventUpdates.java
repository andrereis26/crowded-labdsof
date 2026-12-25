package com.crowded.core.event.domain.repository;

import java.util.UUID;

/**
 * Tells every instance of Core that what participants see of an event changed, once the current
 * transaction commits: each one drops the stored page and sends the new one on its live streams.
 * The organization's live dashboard reads its own data again on each one, so a change that only the
 * dashboard shows, such as an incident's status, is announced too.
 */
public interface EventUpdates {

  /** Announces that the event's page changed; after the commit when a transaction is open. */
  void announce(UUID eventId);
}
