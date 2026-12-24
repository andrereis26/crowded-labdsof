package com.crowded.core.audit.api.controller;

import com.crowded.core.audit.api.dto.AuditLogEntryResponse;
import com.crowded.core.audit.api.mapper.AuditLogApiMapper;
import com.crowded.core.audit.application.service.AuditLogQueryService;
import com.crowded.core.shared.api.controller.CurrentUser;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The audit log, for a platform administrator (API Outline, Administration). Read-only. */
@RestController
public class AuditLogController {

  private final AuditLogQueryService service;
  private final AuditLogApiMapper mapper;

  AuditLogController(AuditLogQueryService service, AuditLogApiMapper mapper) {
    this.service = service;
    this.mapper = mapper;
  }

  /** What was done to an event, even a deleted one, the oldest entry first. */
  @GetMapping("/admin/events/{eventId}/audit-log")
  public List<AuditLogEntryResponse> listByEvent(
      @AuthenticationPrincipal Jwt token, @PathVariable UUID eventId) {
    return mapper.toResponses(service.listByEvent(CurrentUser.id(token), eventId));
  }
}
