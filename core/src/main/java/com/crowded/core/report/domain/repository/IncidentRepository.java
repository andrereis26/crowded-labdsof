package com.crowded.core.report.domain.repository;

import com.crowded.core.report.domain.model.Incident;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The incidents participants' reports were grouped into. */
public interface IncidentRepository {

  /** The event's incidents, the newest first; empty when it has none. */
  List<Incident> findByEvent(UUID eventId);

  /**
   * The incident with {@code id}, locked until the caller's transaction ends, so two members never
   * change it at once; empty when there is none.
   */
  Optional<Incident> findByIdForUpdate(UUID id);

  /** Stores the incident's new status, in the caller's transaction. */
  void save(Incident incident);
}
