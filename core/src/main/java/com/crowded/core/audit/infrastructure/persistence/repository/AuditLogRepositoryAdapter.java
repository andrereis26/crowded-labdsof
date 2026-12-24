package com.crowded.core.audit.infrastructure.persistence.repository;

import com.crowded.core.audit.domain.model.AuditLogEntry;
import com.crowded.core.audit.domain.repository.AuditLogRepository;
import com.crowded.core.audit.infrastructure.persistence.mapper.AuditLogEntryPersistenceMapper;
import com.crowded.core.shared.infrastructure.persistence.JsonColumnConverter;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Repository;

/** {@link AuditLogRepository} on PostgreSQL. */
@Repository
class AuditLogRepositoryAdapter implements AuditLogRepository {

  private final SpringDataAuditLogRepository entries;
  private final AuditLogEntryPersistenceMapper mapper;
  private final JsonColumnConverter json;

  AuditLogRepositoryAdapter(
      SpringDataAuditLogRepository entries,
      AuditLogEntryPersistenceMapper mapper,
      JsonColumnConverter json) {
    this.entries = entries;
    this.mapper = mapper;
    this.json = json;
  }

  @Override
  public void save(AuditLogEntry entry) {
    entries.save(mapper.toEntity(entry));
  }

  @Override
  public List<AuditLogEntry> findByEvent(UUID eventId) {
    return entries.findByEventIdOrderByOccurredAtAscIdAsc(eventId).stream()
        .map(entity -> mapper.toDomain(entity, json))
        .toList();
  }
}
