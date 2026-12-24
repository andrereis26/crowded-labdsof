package com.crowded.core.audit.api.mapper;

import com.crowded.core.audit.api.dto.AuditLogEntryResponse;
import com.crowded.core.audit.domain.model.AuditLogEntry;
import java.util.List;
import java.util.Map;
import org.mapstruct.Mapper;

/** Maps audit log entries to responses. */
@Mapper
public interface AuditLogApiMapper {

  List<AuditLogEntryResponse> toResponses(List<AuditLogEntry> entries);

  AuditLogEntryResponse toResponse(AuditLogEntry entry);

  /** The details as they are: the response makes its own read-only copy. */
  default Map<String, Object> toDetails(Map<String, Object> details) {
    return details;
  }
}
