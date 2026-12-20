package com.crowded.core.report.api.controller;

import com.crowded.core.report.api.dto.AnswerConfirmationRequest;
import com.crowded.core.report.api.dto.ConfirmationPromptResponse;
import com.crowded.core.report.api.mapper.ReportApiMapper;
import com.crowded.core.report.application.service.ConfirmationService;
import com.crowded.core.shared.api.controller.CurrentUser;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Prompts to confirm other participants' reports, and the answers (API Outline). */
@RestController
public class ConfirmationController {

  private final ConfirmationService service;
  private final ReportApiMapper mapper;

  ConfirmationController(ConfirmationService service, ReportApiMapper mapper) {
    this.service = service;
    this.mapper = mapper;
  }

  /** The report the participant was asked to confirm. */
  @GetMapping("/reports/{reportId}/confirmation")
  public ConfirmationPromptResponse prompt(
      @PathVariable UUID reportId, @AuthenticationPrincipal Jwt token) {
    return mapper.toResponse(service.prompt(CurrentUser.id(token), reportId));
  }

  /** Answers "Yes" or "No", once, from near the venue. */
  @PutMapping("/reports/{reportId}/confirmation")
  public ResponseEntity<Void> answer(
      @PathVariable UUID reportId,
      @Valid @RequestBody AnswerConfirmationRequest request,
      @AuthenticationPrincipal Jwt token) {
    service.answer(mapper.toCommand(reportId, CurrentUser.id(token), request));
    return ResponseEntity.noContent().build();
  }
}
