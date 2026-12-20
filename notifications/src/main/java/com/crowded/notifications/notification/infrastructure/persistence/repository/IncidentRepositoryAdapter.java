package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.domain.model.Incident;
import com.crowded.notifications.notification.domain.repository.IncidentRepository;
import com.crowded.notifications.notification.infrastructure.persistence.mapper.IncidentPersistenceMapper;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** {@link IncidentRepository} on Core's {@code incident} in PostgreSQL. */
@Repository
class IncidentRepositoryAdapter implements IncidentRepository {

  private final SpringDataIncidentRepository incidents;
  private final IncidentPersistenceMapper mapper;

  IncidentRepositoryAdapter(
      SpringDataIncidentRepository incidents, IncidentPersistenceMapper mapper) {
    this.incidents = incidents;
    this.mapper = mapper;
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<Incident> findById(UUID incidentId) {
    return incidents.findIncidentById(incidentId).map(mapper::toDomain);
  }
}
