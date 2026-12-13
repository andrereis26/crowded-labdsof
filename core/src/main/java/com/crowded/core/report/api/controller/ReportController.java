package com.crowded.core.report.api.controller;

import com.crowded.core.report.api.dto.SubmitReportRequest;
import com.crowded.core.report.api.dto.SubmittedReportResponse;
import com.crowded.core.report.api.mapper.ReportApiMapper;
import com.crowded.core.report.application.service.ReportService;
import com.crowded.core.report.domain.model.ReportPhoto;
import com.crowded.core.shared.api.controller.CurrentUser;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Participants' reports and their photos (API Outline, "Report and confirm"). */
@RestController
public class ReportController {

  private final ReportService service;
  private final ReportApiMapper mapper;

  ReportController(ReportService service, ReportApiMapper mapper) {
    this.service = service;
    this.mapper = mapper;
  }

  /** Reports something at the event, with an optional photo in the same request. */
  @PostMapping(path = "/events/{eventId}/reports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<SubmittedReportResponse> submit(
      @PathVariable UUID eventId,
      @Valid @RequestPart("report") SubmitReportRequest report,
      @RequestPart(name = "photo", required = false) MultipartFile photo,
      @AuthenticationPrincipal Jwt token)
      throws IOException {
    SubmittedReportResponse response =
        mapper.toResponse(
            service.submit(
                mapper.toCommand(
                    eventId,
                    CurrentUser.id(token),
                    report,
                    photo == null ? null : photo.getBytes())));
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  /** A report's photo, for its reporter or the event's organization; never cached. */
  @GetMapping("/reports/{reportId}/photo")
  public ResponseEntity<byte[]> photo(
      @PathVariable UUID reportId, @AuthenticationPrincipal Jwt token) {
    ReportPhoto photo = service.photo(CurrentUser.id(token), reportId);
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(photo.getImage().mediaType()))
        .cacheControl(CacheControl.noStore())
        .body(photo.getImage().content());
  }
}
