package com.crowded.core.audit.application.service;

import com.crowded.core.audit.domain.model.AuditLogEntry;
import com.crowded.core.audit.domain.repository.AuditLogRepository;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records actions in the audit log, in the caller's transaction, and logs each one under {@code
 * audit}, which the Audit log dashboard reads. The details stay in the database, as they may name
 * people.
 */
@Service
public class AuditLog {

  private static final Logger log = LoggerFactory.getLogger(AuditLog.class);

  private final AuditLogRepository entries;
  private final Clock clock;

  public AuditLog(AuditLogRepository entries, Clock clock) {
    this.entries = entries;
    this.clock = clock;
  }

  /**
   * Records that {@code actorId} did {@code action} to an entity of an event. Without an actor when
   * the account that did it no longer exists.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void record(
      UUID actorId,
      UUID eventId,
      String action,
      String entityType,
      UUID entityId,
      Map<String, Object> details) {
    entries.save(
        AuditLogEntry.record(
            actorId, eventId, action, entityType, entityId, details, clock.instant()));
    LoggingEventBuilder line =
        log.atInfo()
            .addKeyValue("audit.action", action)
            .addKeyValue("audit.entityType", entityType)
            .addKeyValue("audit.entityId", entityId);
    if (actorId != null) {
      line = line.addKeyValue("audit.actorId", actorId);
    }
    if (eventId != null) {
      line = line.addKeyValue("audit.eventId", eventId);
    }
    line.log("Audited {} of {} {} by user {}", action, entityType, entityId, actorId);
  }
}
