package com.crowded.core.audit.infrastructure.persistence.mapper;

import com.crowded.core.audit.domain.model.AuditLogEntry;
import com.crowded.core.audit.infrastructure.persistence.entity.AuditLogEntryEntity;
import com.crowded.core.shared.infrastructure.persistence.JsonColumnConverter;
import org.mapstruct.Mapper;

/** Maps audit log entries to and from {@code audit_log_entry} rows; details become JSON. */
@Mapper(uses = JsonColumnConverter.class)
public interface AuditLogEntryPersistenceMapper {

  AuditLogEntryEntity toEntity(AuditLogEntry entry);

  /** The entry in {@code entity}, with its details read by {@code json}. */
  default AuditLogEntry toDomain(AuditLogEntryEntity entity, JsonColumnConverter json) {
    return AuditLogEntry.restore(
        entity.getId(),
        entity.getActorId(),
        entity.getEventId(),
        entity.getAction(),
        entity.getEntityType(),
        entity.getEntityId(),
        json.toMap(entity.getDetails()),
        entity.getOccurredAt());
  }
}
