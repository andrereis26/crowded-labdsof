package com.crowded.core.report.api.controller;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.crowded.core.report.api.mapper.RecognitionApiMapperImpl;
import com.crowded.core.report.application.dto.Contribution;
import com.crowded.core.report.application.dto.ContributionRecognition;
import com.crowded.core.report.application.dto.ContributionType;
import com.crowded.core.report.application.dto.RecognitionResult;
import com.crowded.core.report.application.service.ContributionService;
import com.crowded.core.report.application.service.RecognitionService;
import com.crowded.core.report.domain.model.IncidentStatus;
import com.crowded.core.report.domain.model.RecognitionImpact;
import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.infrastructure.config.SecurityConfiguration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// The key location only has to resolve: the mocked decoder below replaces the one built from it.
@WebMvcTest(
    controllers = RecognitionController.class,
    properties = "JWT_PUBLIC_KEY_LOCATION=file:unused.pem")
@Import({SecurityConfiguration.class, RecognitionApiMapperImpl.class})
class RecognitionControllerTest {

  private static final UUID REPORT = UUID.randomUUID();
  private static final UUID RECOGNITION = UUID.randomUUID();
  private static final UUID USER = UUID.randomUUID();
  private static final Instant NOW = Instant.parse("2026-12-12T21:00:00Z");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private RecognitionService recognitions;
  @MockitoBean private ContributionService contributions;
  @MockitoBean private JwtDecoder jwtDecoder;

  @Test
  void marksAReportHelpfulAndAnswersWhatItLedTo() throws Exception {
    when(recognitions.markHelpful(USER, REPORT))
        .thenReturn(new RecognitionResult(RECOGNITION, RecognitionImpact.ALERT_SENT, 1240));

    mockMvc
        .perform(asUser(post("/reports/{reportId}/helpful", REPORT).with(csrf())))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.recognitionId").value(RECOGNITION.toString()))
        .andExpect(jsonPath("$.impact").value("ALERT_SENT"))
        .andExpect(jsonPath("$.reachedUsers").value(1240));
  }

  @Test
  void answersAReportAlreadyMarkedAsAConflict() throws Exception {
    when(recognitions.markHelpful(USER, REPORT))
        .thenThrow(new ConflictException("ALREADY_RECOGNIZED", "Already."));

    mockMvc
        .perform(asUser(post("/reports/{reportId}/helpful", REPORT).with(csrf())))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ALREADY_RECOGNIZED"));
  }

  @Test
  void listsTheCallersOwnContributions() throws Exception {
    when(contributions.list(USER))
        .thenReturn(
            List.of(
                new Contribution(
                    ContributionType.REPORT,
                    REPORT,
                    REPORT,
                    UUID.randomUUID(),
                    "Festival Margens",
                    "ON_SITE_PROBLEM",
                    "Falta de água no bar",
                    NOW,
                    null,
                    6,
                    true,
                    IncidentStatus.RESOLVED,
                    new ContributionRecognition(
                        RECOGNITION, RecognitionImpact.INCIDENT_RESOLVED, null, NOW, 18L))));

    mockMvc
        .perform(asUser(get("/me/contributions")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].type").value("REPORT"))
        .andExpect(jsonPath("$[0].eventName").value("Festival Margens"))
        .andExpect(jsonPath("$[0].confirmedBy").value(6))
        .andExpect(jsonPath("$[0].confirmed").value(true))
        .andExpect(jsonPath("$[0].incidentStatus").value("RESOLVED"))
        .andExpect(jsonPath("$[0].recognition.impact").value("INCIDENT_RESOLVED"))
        .andExpect(jsonPath("$[0].recognition.resolvedAfterMinutes").value(18));
  }

  @Test
  void refusesARequestWithoutAToken() throws Exception {
    mockMvc
        .perform(post("/reports/{reportId}/helpful", REPORT).with(csrf()))
        .andExpect(status().isUnauthorized());
    mockMvc.perform(get("/me/contributions")).andExpect(status().isUnauthorized());
  }

  private static MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder request) {
    return request.with(jwt().jwt(token -> token.subject(USER.toString())));
  }
}
