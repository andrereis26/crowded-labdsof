package com.crowded.core.event.domain.repository;

import com.crowded.core.event.domain.model.OpenIncident;
import java.util.List;
import java.util.UUID;

/** The incidents of an event that its organization has not resolved. */
public interface OpenIncidentRepository {

  /** The event's open and acknowledged incidents, the oldest first; empty when it has none. */
  List<OpenIncident> findByEvent(UUID eventId);
}
