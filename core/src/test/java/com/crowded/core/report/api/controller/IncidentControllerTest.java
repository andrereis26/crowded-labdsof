package com.crowded.core.report.api.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.report.api.mapper.IncidentApiMapperImpl;
import com.crowded.core.report.application.dto.IncidentOverview;
import com.crowded.core.report.application.dto.IncidentReport;
import com.crowded.core.report.application.service.IncidentService;
import com.crowded.core.report.application.service.ReportGroupingService;
import com.crowded.core.report.domain.model.ConfidenceLevel;
import com.crowded.core.report.domain.model.GroupingMethod;
import com.crowded.core.report.domain.model.IncidentStatus;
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

// The key location only has to resolve: the mocked decoder below replaces the one built from it.
@WebMvcTest(
    controllers = IncidentController.class,
    properties = "JWT_PUBLIC_KEY_LOCATION=file:unused.pem")
@Import({SecurityConfiguration.class, IncidentApiMapperImpl.class})
class IncidentControllerTest {

  private static final UUID EVENT = UUID.randomUUID();
  private static final UUID INCIDENT = UUID.randomUUID();
  private static final UUID REPORT = UUID.randomUUID();
  private static final UUID USER = UUID.randomUUID();
  private static final Instant NOW = Instant.parse("2026-12-12T21:00:00Z");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private IncidentService service;
  @MockitoBean private ReportGroupingService grouping;
  @MockitoBean private JwtDecoder jwtDecoder;

  @Test
  void listsTheIncidentsWithTheirReportsAndNoReporter() throws Exception {
    when(service.list(USER, EVENT, IncidentStatus.OPEN))
        .thenReturn(
            List.of(
                new IncidentOverview(
                    INCIDENT,
                    "Entrada Sul muito lotada",
                    IncidentStatus.OPEN,
                    GroupingMethod.AI_SIMILARITY,
                    NOW,
                    List.of(
                        new IncidentReport(
                            REPORT,
                            "CROWD_LEVEL",
                            "Muita gente.",
                            CrowdLevel.FULL,
                            null,
                            null,
                            NOW,
                            ConfidenceLevel.HIGH,
                            true,
                            true)))));

    mockMvc
        .perform(asUser(get("/events/{eventId}/incidents?status=OPEN", EVENT)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(INCIDENT.toString()))
        .andExpect(jsonPath("$[0].summary").value("Entrada Sul muito lotada"))
        .andExpect(jsonPath("$[0].status").value("OPEN"))
        .andExpect(jsonPath("$[0].groupingMethod").value("AI_SIMILARITY"))
        .andExpect(jsonPath("$[0].createdAt").value(NOW.toString()))
        .andExpect(jsonPath("$[0].reports[0].id").value(REPORT.toString()))
        .andExpect(jsonPath("$[0].reports[0].categoryCode").value("CROWD_LEVEL"))
        .andExpect(jsonPath("$[0].reports[0].description").value("Muita gente."))
        .andExpect(jsonPath("$[0].reports[0].reportedCrowdLevel").value("FULL"))
        .andExpect(jsonPath("$[0].reports[0].reportedAt").value(NOW.toString()))
        .andExpect(jsonPath("$[0].reports[0].confidenceLevel").value("HIGH"))
        .andExpect(jsonPath("$[0].reports[0].hasPhoto").value(true))
        .andExpect(jsonPath("$[0].reports[0].helpful").value(true))
        .andExpect(jsonPath("$[0].reports[0].userId").doesNotExist())
        .andExpect(jsonPath("$[0].reports[0].reporterId").doesNotExist());
  }

  @Test
  void changesTheStatusAndAnswersTheNewOne() throws Exception {
    when(service.changeStatus(USER, INCIDENT, IncidentStatus.RESOLVED))
        .thenReturn(IncidentStatus.RESOLVED);

    mockMvc
        .perform(asUser(change("{\"status\": \"RESOLVED\"}")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("RESOLVED"));
    verify(service).changeStatus(USER, INCIDENT, IncidentStatus.RESOLVED);
  }

  @Test
  void answersEachKindOfRefusalAsAProblemWithItsCode() throws Exception {
    when(service.changeStatus(any(), any(), any()))
        .thenThrow(new NotAllowedException("NOT_EVENT_ORGANIZATION", "Not yours."))
        .thenThrow(new ConflictException("INCIDENT_ALREADY_RESOLVED", "Resolved."));

    mockMvc
        .perform(asUser(change("{\"status\": \"ACKNOWLEDGED\"}")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("NOT_EVENT_ORGANIZATION"));
    mockMvc
        .perform(asUser(change("{\"status\": \"RESOLVED\"}")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("INCIDENT_ALREADY_RESOLVED"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"{}", "{\"status\": \"CLOSED\"}", "{\"status\": null}"})
  void refusesAMissingOrUnknownStatus(String body) throws Exception {
    mockMvc.perform(asUser(change(body))).andExpect(status().isBadRequest());
    verifyNoInteractions(service);
  }

  @Test
  void splitsReportsOutAndAnswersTheNewIncident() throws Exception {
    UUID separate = UUID.randomUUID();
    when(grouping.split(USER, INCIDENT, List.of(REPORT))).thenReturn(separate);

    mockMvc
        .perform(asUser(split("{\"reportIds\": [\"" + REPORT + "\"]}")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.incidentId").value(separate.toString()));
  }

  @ParameterizedTest
  @ValueSource(strings = {"{}", "{\"reportIds\": []}", "{\"reportIds\": [null]}"})
  void refusesASplitWithoutReports(String body) throws Exception {
    mockMvc.perform(asUser(split(body))).andExpect(status().isBadRequest());
    mockMvc.perform(split(body)).andExpect(status().isUnauthorized());
    verifyNoInteractions(grouping);
  }

  @Test
  void refusesARequestWithoutAToken() throws Exception {
    mockMvc.perform(change("{\"status\": \"RESOLVED\"}")).andExpect(status().isUnauthorized());
    mockMvc.perform(get("/events/{eventId}/incidents", EVENT)).andExpect(status().isUnauthorized());
    verifyNoInteractions(service);
  }

  private static MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder request) {
    return request.with(jwt().jwt(token -> token.subject(USER.toString())));
  }

  private static MockHttpServletRequestBuilder split(String body) {
    return post("/incidents/{incidentId}/split", INCIDENT)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .with(csrf());
  }

  private static MockHttpServletRequestBuilder change(String body) {
    return patch("/incidents/{incidentId}", INCIDENT)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        // MockMvc sends no bearer header, so the CSRF check applies; real API calls skip it.
        .with(csrf());
  }
}
