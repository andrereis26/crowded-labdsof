package com.crowded.core.report.api.controller;

import com.crowded.core.report.api.dto.ChangeIncidentStatusRequest;
import com.crowded.core.report.api.dto.IncidentResponse;
import com.crowded.core.report.api.dto.IncidentStatusResponse;
import com.crowded.core.report.api.dto.SplitIncidentRequest;
import com.crowded.core.report.api.dto.SplitIncidentResponse;
import com.crowded.core.report.api.mapper.IncidentApiMapper;
import com.crowded.core.report.application.service.IncidentService;
import com.crowded.core.report.application.service.ReportGroupingService;
import com.crowded.core.report.domain.model.IncidentStatus;
import com.crowded.core.shared.api.controller.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The incidents of an event, for its organization (API Outline, "Incidents and reports"). */
@RestController
public class IncidentController {

  private final IncidentService service;
  private final ReportGroupingService grouping;
  private final IncidentApiMapper mapper;

  IncidentController(
      IncidentService service, ReportGroupingService grouping, IncidentApiMapper mapper) {
    this.service = service;
    this.grouping = grouping;
    this.mapper = mapper;
  }

  @GetMapping("/events/{eventId}/incidents")
  public List<IncidentResponse> list(
      @PathVariable UUID eventId,
      @RequestParam(required = false) IncidentStatus status,
      @AuthenticationPrincipal Jwt token) {
    return mapper.toResponses(service.list(CurrentUser.id(token), eventId, status));
  }

  /** Acknowledges or resolves the incident; its reporters are notified. */
  @PatchMapping("/incidents/{incidentId}")
  public IncidentStatusResponse changeStatus(
      @PathVariable UUID incidentId,
      @Valid @RequestBody ChangeIncidentStatusRequest request,
      @AuthenticationPrincipal Jwt token) {
    return mapper.toResponse(
        service.changeStatus(CurrentUser.id(token), incidentId, request.status()));
  }

  /** Moves wrongly grouped reports out of the incident, to a new one of their own. */
  @PostMapping("/incidents/{incidentId}/split")
  @ResponseStatus(HttpStatus.CREATED)
  public SplitIncidentResponse split(
      @PathVariable UUID incidentId,
      @Valid @RequestBody SplitIncidentRequest request,
      @AuthenticationPrincipal Jwt token) {
    return new SplitIncidentResponse(
        grouping.split(CurrentUser.id(token), incidentId, request.reportIds()));
  }
}
