package com.crowded.core.event.api.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.crowded.core.event.api.mapper.SurveyApiMapperImpl;
import com.crowded.core.event.application.dto.AnswerSurveyCommand;
import com.crowded.core.event.application.dto.PublishSurveyCommand;
import com.crowded.core.event.application.dto.SurveyView;
import com.crowded.core.event.application.service.SurveyService;
import com.crowded.core.event.domain.model.SurveyResponse;
import com.crowded.core.event.domain.model.SurveyResults;
import com.crowded.core.event.domain.model.SurveyType;
import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.infrastructure.config.SecurityConfiguration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// The key location only has to resolve: the mocked decoder below replaces the one built from it.
@WebMvcTest(
    controllers = SurveyController.class,
    properties = "JWT_PUBLIC_KEY_LOCATION=file:unused.pem")
@Import({SecurityConfiguration.class, SurveyApiMapperImpl.class})
class SurveyControllerTest {

  private static final UUID EVENT = UUID.randomUUID();
  private static final UUID SURVEY = UUID.randomUUID();
  private static final UUID USER = UUID.randomUUID();
  private static final Instant NOW = Instant.parse("2026-11-20T21:00:00Z");
  private static final String CONFIRMATION =
      """
      {"type": "CONFIRMATION", "text": "A Porta B continua fechada?",
       "options": ["Sim", "Não"], "urgent": true, "closesAt": "2026-11-20T22:00:00Z"}""";

  @Autowired private MockMvc mockMvc;

  @MockitoBean private SurveyService service;
  @MockitoBean private JwtDecoder jwtDecoder;

  @Test
  void publishesTheSurveyAndAnswersItWithItsEmptyResults() throws Exception {
    when(service.publish(any()))
        .thenReturn(view(null, new SurveyResults(0, List.of(0, 0), List.of())));

    mockMvc
        .perform(asUser(post("/events/{eventId}/surveys", EVENT), CONFIRMATION))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(SURVEY.toString()))
        .andExpect(jsonPath("$.type").value("CONFIRMATION"))
        .andExpect(jsonPath("$.options[1]").value("Não"))
        .andExpect(jsonPath("$.urgent").value(true))
        .andExpect(jsonPath("$.publishedAt").value(NOW.toString()))
        .andExpect(jsonPath("$.open").value(true))
        .andExpect(jsonPath("$.results.counts[0]").value(0));
    verify(service)
        .publish(
            new PublishSurveyCommand(
                EVENT,
                USER,
                SurveyType.CONFIRMATION,
                "A Porta B continua fechada?",
                List.of("Sim", "Não"),
                true,
                Instant.parse("2026-11-20T22:00:00Z")));
  }

  @Test
  void listsTheSurveysWithTheParticipantsOwnAnswer() throws Exception {
    when(service.list(USER, EVENT)).thenReturn(List.of(view("Sim", null)));

    mockMvc
        .perform(get("/events/{eventId}/surveys", EVENT).with(user()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].text").value("A Porta B continua fechada?"))
        .andExpect(jsonPath("$[0].myAnswer").value("Sim"))
        .andExpect(jsonPath("$[0].results").doesNotExist());
  }

  @Test
  void recordsTheAnswer() throws Exception {
    when(service.answer(any())).thenReturn(new SurveyResponse(SURVEY, USER, "Sim", NOW));

    mockMvc
        .perform(asUser(put("/surveys/{surveyId}/response", SURVEY), "{\"answer\": \"Sim\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.answer").value("Sim"))
        .andExpect(jsonPath("$.respondedAt").value(NOW.toString()));
    verify(service).answer(new AnswerSurveyCommand(SURVEY, USER, "Sim"));
  }

  @Test
  void answersARefusalAsAProblemWithItsCode() throws Exception {
    when(service.answer(any()))
        .thenThrow(new NotAllowedException("NOT_CONNECTED", "Not connected."))
        .thenThrow(new ConflictException("SURVEY_CLOSED", "Closed."));

    mockMvc
        .perform(asUser(put("/surveys/{surveyId}/response", SURVEY), "{\"answer\": \"Sim\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("NOT_CONNECTED"));
    mockMvc
        .perform(asUser(put("/surveys/{surveyId}/response", SURVEY), "{\"answer\": \"Sim\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SURVEY_CLOSED"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"text\": \"Pergunta?\", \"urgent\": false}",
        "{\"type\": \"IDEA\", \"text\": \"Pergunta?\"}",
        "{\"type\": \"POLL\", \"text\": \"Pergunta?\", \"urgent\": false}",
        "{\"type\": \"IDEA\", \"text\": \"  \", \"urgent\": false}",
        "{\"type\": \"CHOICE\", \"text\": \"Pergunta?\", \"options\": [\"A\", \" \"], \"urgent\": true}",
        "{}"
      })
  void refusesAMissingOrUnknownTypeAMissingUrgencyAndAMissingQuestion(String body)
      throws Exception {
    mockMvc
        .perform(asUser(post("/events/{eventId}/surveys", EVENT), body))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(service);
  }

  @Test
  void refusesABlankAnswerAndARequestWithoutAToken() throws Exception {
    mockMvc
        .perform(asUser(put("/surveys/{surveyId}/response", SURVEY), "{\"answer\": \" \"}"))
        .andExpect(status().isBadRequest());
    mockMvc.perform(get("/events/{eventId}/surveys", EVENT)).andExpect(status().isUnauthorized());
    verifyNoInteractions(service);
  }

  private static SurveyView view(String myAnswer, SurveyResults results) {
    return new SurveyView(
        SURVEY,
        SurveyType.CONFIRMATION,
        "A Porta B continua fechada?",
        List.of("Sim", "Não"),
        true,
        NOW,
        null,
        true,
        myAnswer,
        results);
  }

  private static RequestPostProcessor user() {
    return jwt().jwt(token -> token.subject(USER.toString()));
  }

  private static MockHttpServletRequestBuilder asUser(
      MockHttpServletRequestBuilder request, String body) {
    return request
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .with(user())
        // MockMvc sends no bearer header, so the CSRF check applies; real API calls skip it.
        .with(csrf());
  }
}
