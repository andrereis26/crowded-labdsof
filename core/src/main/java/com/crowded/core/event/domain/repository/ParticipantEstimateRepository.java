package com.crowded.core.event.domain.repository;

import com.crowded.core.event.domain.model.ParticipantEstimate;
import java.util.List;
import java.util.UUID;

/** The reports of an event that participants confirmed enough to be shown as estimates. */
public interface ParticipantEstimateRepository {

  /**
   * The reports of the event with Medium or High confidence, never those of a personal category,
   * the most recently updated first; empty for none.
   */
  List<ParticipantEstimate> findByEvent(UUID eventId);
}
