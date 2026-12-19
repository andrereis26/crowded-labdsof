package com.crowded.core.event.api.controller;

import com.crowded.core.event.api.dto.AlertDraftResponse;
import com.crowded.core.event.api.dto.DraftAlertRequest;
import com.crowded.core.event.api.mapper.AlertDraftApiMapper;
import com.crowded.core.event.api.mapper.FreshnessViews;
import com.crowded.core.event.application.service.AlertDraftService;
import com.crowded.core.shared.api.controller.CurrentUser;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Alert drafts written by AI for an organization's member (API Outline, journey 5). A draft is only
 * an answer: nothing is stored or sent until the member sends it as an alert.
 */
@RestController
public class AlertDraftController {

  private final AlertDraftService service;
  private final AlertDraftApiMapper mapper;
  private final FreshnessViews freshness;

  AlertDraftController(
      AlertDraftService service, AlertDraftApiMapper mapper, FreshnessViews freshness) {
    this.service = service;
    this.mapper = mapper;
    this.freshness = freshness;
  }

  @PostMapping("/events/{eventId}/alerts/draft")
  public AlertDraftResponse draft(
      @PathVariable UUID eventId,
      @AuthenticationPrincipal Jwt token,
      @Valid @RequestBody DraftAlertRequest request) {
    return mapper.toResponse(
        service.draft(mapper.toCommand(eventId, CurrentUser.id(token), request)), freshness.now());
  }
}
