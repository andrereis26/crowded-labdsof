package com.crowded.core.audit.infrastructure.persistence.repository;

import com.crowded.core.audit.infrastructure.persistence.entity.AuditLogEntryEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Spring Data access to {@code audit_log_entry}, without any method that deletes. */
interface SpringDataAuditLogRepository extends Repository<AuditLogEntryEntity, UUID> {

  AuditLogEntryEntity save(AuditLogEntryEntity entry);

  List<AuditLogEntryEntity> findByEventIdOrderByOccurredAtAscIdAsc(UUID eventId);
}
