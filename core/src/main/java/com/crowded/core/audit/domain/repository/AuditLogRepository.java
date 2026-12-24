package com.crowded.core.audit.domain.repository;

import com.crowded.core.audit.domain.model.AuditLogEntry;
import java.util.List;
import java.util.UUID;

/** The audit log: entries are added and read, never changed or removed. */
public interface AuditLogRepository {

  void save(AuditLogEntry entry);

  /** The entries of an event, the oldest first; empty when it has none. */
  List<AuditLogEntry> findByEvent(UUID eventId);
}
