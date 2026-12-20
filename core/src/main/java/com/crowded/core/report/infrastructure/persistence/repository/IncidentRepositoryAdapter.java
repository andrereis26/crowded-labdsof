package com.crowded.core.report.infrastructure.persistence.repository;

import com.crowded.core.report.domain.model.Incident;
import com.crowded.core.report.domain.repository.IncidentRepository;
import com.crowded.core.report.infrastructure.persistence.mapper.ReportPersistenceMapper;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

/** {@link IncidentRepository} on PostgreSQL. */
@Repository
class IncidentRepositoryAdapter implements IncidentRepository {

  private final SpringDataIncidentRepository incidents;
  private final ReportPersistenceMapper mapper;

  IncidentRepositoryAdapter(
      SpringDataIncidentRepository incidents, ReportPersistenceMapper mapper) {
    this.incidents = incidents;
    this.mapper = mapper;
  }

  @Override
  public List<Incident> findByEvent(UUID eventId) {
    return incidents.findByEventIdOrderByCreatedAtDesc(eventId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public Optional<Incident> findByIdForUpdate(UUID id) {
    return incidents.findForUpdateById(id).map(mapper::toDomain);
  }

  @Override
  public void save(Incident incident) {
    incidents.save(mapper.toEntity(incident));
  }
}
