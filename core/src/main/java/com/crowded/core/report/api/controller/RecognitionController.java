package com.crowded.core.report.api.controller;

import com.crowded.core.report.api.dto.ContributionResponse;
import com.crowded.core.report.api.dto.RecognitionResponse;
import com.crowded.core.report.api.mapper.RecognitionApiMapper;
import com.crowded.core.report.application.service.ContributionService;
import com.crowded.core.report.application.service.RecognitionService;
import com.crowded.core.shared.api.controller.CurrentUser;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Recognitions and the participant's private contribution history (API Outline, "Incidents and
 * reports" and "Account").
 */
@RestController
public class RecognitionController {

  private final RecognitionService recognitions;
  private final ContributionService contributions;
  private final RecognitionApiMapper mapper;

  RecognitionController(
      RecognitionService recognitions,
      ContributionService contributions,
      RecognitionApiMapper mapper) {
    this.recognitions = recognitions;
    this.contributions = contributions;
    this.mapper = mapper;
  }

  /** Marks the report as helpful; its reporter is told, unless they turned recognitions off. */
  @PostMapping("/reports/{reportId}/helpful")
  public ResponseEntity<RecognitionResponse> markHelpful(
      @PathVariable UUID reportId, @AuthenticationPrincipal Jwt token) {
    RecognitionResponse response =
        mapper.toResponse(recognitions.markHelpful(CurrentUser.id(token), reportId));
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  /** The caller's own reports and answers, the newest first. */
  @GetMapping("/me/contributions")
  public List<ContributionResponse> contributions(@AuthenticationPrincipal Jwt token) {
    return mapper.toResponses(contributions.list(CurrentUser.id(token)));
  }
}
