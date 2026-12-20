package com.crowded.notifications.notification.domain.repository;

import com.crowded.notifications.notification.domain.model.Incident;
import java.util.Optional;
import java.util.UUID;

/** The incidents Core records. */
public interface IncidentRepository {

  /** The incident {@code incidentId}, or empty when it does not exist. */
  Optional<Incident> findById(UUID incidentId);
}
