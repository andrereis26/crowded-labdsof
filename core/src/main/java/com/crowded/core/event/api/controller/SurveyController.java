package com.crowded.core.event.api.controller;

import com.crowded.core.event.api.dto.AnswerSurveyRequest;
import com.crowded.core.event.api.dto.EventSurveyResponse;
import com.crowded.core.event.api.dto.PublishSurveyRequest;
import com.crowded.core.event.api.dto.SurveyAnswerResponse;
import com.crowded.core.event.api.mapper.SurveyApiMapper;
import com.crowded.core.event.application.service.SurveyService;
import com.crowded.core.shared.api.controller.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The surveys on an event's page and their answers (API Outline, journey 5). */
@RestController
public class SurveyController {

  private final SurveyService service;
  private final SurveyApiMapper mapper;

  SurveyController(SurveyService service, SurveyApiMapper mapper) {
    this.service = service;
    this.mapper = mapper;
  }

  @PostMapping("/events/{eventId}/surveys")
  @ResponseStatus(HttpStatus.CREATED)
  public EventSurveyResponse publish(
      @PathVariable UUID eventId,
      @AuthenticationPrincipal Jwt token,
      @Valid @RequestBody PublishSurveyRequest request) {
    return mapper.toResponse(
        service.publish(mapper.toCommand(eventId, CurrentUser.id(token), request)));
  }

  @GetMapping("/events/{eventId}/surveys")
  public List<EventSurveyResponse> list(
      @PathVariable UUID eventId, @AuthenticationPrincipal Jwt token) {
    return mapper.toResponses(service.list(CurrentUser.id(token), eventId));
  }

  @PutMapping("/surveys/{surveyId}/response")
  public SurveyAnswerResponse answer(
      @PathVariable UUID surveyId,
      @AuthenticationPrincipal Jwt token,
      @Valid @RequestBody AnswerSurveyRequest request) {
    return mapper.toResponse(
        service.answer(mapper.toAnswerCommand(surveyId, CurrentUser.id(token), request)));
  }
}
