package com.crowded.core.report.api.controller;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.report.api.mapper.ReportApiMapperImpl;
import com.crowded.core.report.application.dto.AnswerConfirmationCommand;
import com.crowded.core.report.application.dto.ConfirmationPrompt;
import com.crowded.core.report.application.service.ConfirmationService;
import com.crowded.core.report.domain.model.ConfirmationAnswer;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.infrastructure.config.SecurityConfiguration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(
    controllers = ConfirmationController.class,
    properties = "JWT_PUBLIC_KEY_LOCATION=file:unused.pem")
@Import({SecurityConfiguration.class, ReportApiMapperImpl.class})
class ConfirmationControllerTest {

  private static final UUID USER = UUID.randomUUID();
  private static final UUID REPORT = UUID.randomUUID();

  @Autowired private MockMvc mockMvc;
  @MockitoBean private ConfirmationService service;
  @MockitoBean private JwtDecoder jwtDecoder;

  @Test
  void showsTheReportTheParticipantWasAskedAbout() throws Exception {
    when(service.prompt(USER, REPORT))
        .thenReturn(
            new ConfirmationPrompt(
                REPORT,
                UUID.randomUUID(),
                "Festival",
                "CROWD_LEVEL",
                CrowdLevel.HIGH,
                null,
                null,
                Instant.parse("2026-12-20T20:00:00Z"),
                null));

    mockMvc
        .perform(asUser(get("/reports/" + REPORT + "/confirmation")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.reportId").value(REPORT.toString()))
        .andExpect(jsonPath("$.reportedCrowdLevel").value("HIGH"))
        .andExpect(jsonPath("$.answer").isEmpty());
  }

  @Test
  void recordsTheAnswerWithTheLocation() throws Exception {
    mockMvc
        .perform(
            asUser(
                answer(
                    "{\"answer\":\"NO\",\"location\":{\"latitude\":41.17,\"longitude\":-8.68}}")))
        .andExpect(status().isNoContent());

    verify(service)
        .answer(new AnswerConfirmationCommand(REPORT, USER, ConfirmationAnswer.NO, 41.17, -8.68));
  }

  @Test
  void answersARefusalAsAProblem() throws Exception {
    AnswerConfirmationCommand command =
        new AnswerConfirmationCommand(REPORT, USER, ConfirmationAnswer.YES, null, null);
    doThrow(new NotAllowedException("NOT_ASKED", "Not asked.")).when(service).answer(command);

    mockMvc
        .perform(asUser(answer("{\"answer\":\"YES\"}")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("NOT_ASKED"));
    mockMvc.perform(asUser(answer("{\"answer\":\"MAYBE\"}"))).andExpect(status().isBadRequest());
  }

  private static MockHttpServletRequestBuilder answer(String body) {
    return put("/reports/" + REPORT + "/confirmation")
        .contentType(MediaType.APPLICATION_JSON)
        .content(body);
  }

  private static MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder request) {
    return request.with(jwt().jwt(token -> token.subject(USER.toString())));
  }
}
