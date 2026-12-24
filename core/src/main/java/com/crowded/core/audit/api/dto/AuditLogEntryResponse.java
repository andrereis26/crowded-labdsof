package com.crowded.core.audit.api.dto;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * An entry in {@code GET /admin/events/{eventId}/audit-log}.
 *
 * @param actorId who did it; null once their account is deleted
 * @param details the facts of the action, which vary by action
 */
public record AuditLogEntryResponse(
    UUID id,
    Instant occurredAt,
    UUID actorId,
    String action,
    String entityType,
    UUID entityId,
    Map<String, Object> details) {

  public AuditLogEntryResponse {
    details = Collections.unmodifiableMap(new LinkedHashMap<>(details));
  }
}
