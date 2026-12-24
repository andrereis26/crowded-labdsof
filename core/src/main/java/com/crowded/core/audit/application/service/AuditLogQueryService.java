package com.crowded.core.audit.application.service;

import com.crowded.core.audit.domain.model.AuditLogEntry;
import com.crowded.core.audit.domain.repository.AuditLogRepository;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.user.application.service.AdministratorGuard;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the audit log for a platform administrator. */
@Service
public class AuditLogQueryService {

  private final AdministratorGuard guard;
  private final AuditLogRepository entries;

  AuditLogQueryService(AdministratorGuard guard, AuditLogRepository entries) {
    this.guard = guard;
    this.entries = entries;
  }

  /**
   * The entries of an event, the oldest first; none when nothing was recorded for it. An event that
   * was deleted keeps its entries.
   *
   * @throws NotAllowedException when the user is not an active administrator
   */
  @Transactional(readOnly = true)
  public List<AuditLogEntry> listByEvent(UUID administratorId, UUID eventId) {
    guard.require(administratorId);
    return entries.findByEvent(eventId);
  }
}
