package com.crowded.jobs.report.domain.repository;

import java.util.UUID;

/** How many reports of an event may be sent to the AI, so one event never uses up its limits. */
public interface AiBudget {

  /** Takes one request of {@code eventId}'s; false when none is left this hour. */
  boolean tryTake(UUID eventId);
}
