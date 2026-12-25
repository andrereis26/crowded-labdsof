package com.crowded.core.event.api.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.crowded.core.event.api.mapper.AlertDraftApiMapperImpl;
import com.crowded.core.event.api.mapper.EventPageApiMapperImpl;
import com.crowded.core.event.api.mapper.FreshnessTestConfiguration;
import com.crowded.core.event.application.dto.DraftAlertCommand;
import com.crowded.core.event.application.service.AlertDraftService;
import com.crowded.core.event.domain.model.AlertDraft;
import com.crowded.core.event.domain.model.AlertFacts;
import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.event.domain.model.CrowdStatus;
import com.crowded.core.event.domain.model.OpenIncident;
import com.crowded.core.event.domain.model.Provenance;
import com.crowded.core.event.domain.model.QueuePoint;
import com.crowded.core.event.domain.model.QueueTime;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.TooManyRequestsException;
import com.crowded.core.shared.domain.exception.UnavailableException;
import com.crowded.core.shared.infrastructure.config.SecurityConfiguration;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// The key location only has to resolve: the mocked decoder below replaces the one built from it.
@WebMvcTest(
    controllers = AlertDraftController.class,
    properties = "JWT_PUBLIC_KEY_LOCATION=file:unused.pem")
@Import({
  SecurityConfiguration.class,
  AlertDraftApiMapperImpl.class,
  EventPageApiMapperImpl.class,
  FreshnessTestConfiguration.class,
  AlertDraftControllerTest.FixedClock.class
})
class AlertDraftControllerTest {

  private static final UUID EVENT = UUID.randomUUID();
  private static final UUID USER = UUID.randomUUID();
  private static final Instant NOW = Instant.parse("2026-11-20T21:00:00Z");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private AlertDraftService service;
  @MockitoBean private JwtDecoder jwtDecoder;

  @TestConfiguration
  static class FixedClock {
    @Bean
    Clock clock() {
      return Clock.fixed(NOW, ZoneOffset.UTC);
    }
  }

  @Test
  void answersTheDraftWithTheFactsItWasWrittenFrom() throws Exception {
    Provenance published = Provenance.organization("Ribeira Live", NOW.minusSeconds(60));
    when(service.draft(new DraftAlertCommand(EVENT, USER, "Porta B fechada, usar C")))
        .thenReturn(
            new AlertDraft(
                "A Porta B está fechada. Usem a Porta C.",
                new AlertFacts(
                    new CrowdStatus(CrowdLevel.HIGH, null, published),
                    List.of(new QueuePoint("Porta C", new QueueTime(5, published))),
                    List.of(new OpenIncident("Entrada Sul muito lotada", NOW.minusSeconds(900))))));

    mockMvc
        .perform(asUser(draft("{\"brief\": \"Porta B fechada, usar C\"}")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.message").value("A Porta B está fechada. Usem a Porta C."))
        .andExpect(jsonPath("$.facts.crowd.level").value("HIGH"))
        .andExpect(jsonPath("$.facts.crowd.provenance.sourceName").value("Ribeira Live"))
        .andExpect(jsonPath("$.facts.crowd.provenance.stale").value(false))
        .andExpect(jsonPath("$.facts.queues[0].pointName").value("Porta C"))
        .andExpect(jsonPath("$.facts.queues[0].waitMinutes").value(5))
        .andExpect(jsonPath("$.facts.openIncidents[0].summary").value("Entrada Sul muito lotada"))
        .andExpect(
            jsonPath("$.facts.openIncidents[0].reportedAt")
                .value(NOW.minusSeconds(900).toString()));
  }

  @Test
  void answersNullForNoCurrentCrowdLevel() throws Exception {
    when(service.draft(any()))
        .thenReturn(new AlertDraft("Mensagem.", new AlertFacts(null, List.of(), List.of())));

    mockMvc
        .perform(asUser(draft("{\"brief\": \"Porta B\"}")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.facts.crowd").doesNotExist())
        .andExpect(jsonPath("$.facts.queues").isEmpty())
        .andExpect(jsonPath("$.facts.openIncidents").isEmpty());
  }

  @ParameterizedTest
  @ValueSource(strings = {"{}", "{\"brief\": \"   \"}"})
  void refusesAMissingBriefWithoutAskingTheService(String body) throws Exception {
    mockMvc.perform(asUser(draft(body))).andExpect(status().isBadRequest());

    verifyNoInteractions(service);
  }

  @Test
  void refusesABriefLongerThanAnAlertsMessage() throws Exception {
    mockMvc
        .perform(asUser(draft("{\"brief\": \"" + "a".repeat(501) + "\"}")))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(service);
  }

  @Test
  void answersServiceUnavailableWhenTheAiCannotHelpSoTheMemberWritesTheAlert() throws Exception {
    when(service.draft(any()))
        .thenThrow(new UnavailableException("AI_UNAVAILABLE", "The AI cannot write a draft now."));

    mockMvc
        .perform(asUser(draft("{\"brief\": \"Porta B\"}")))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"));
  }

  @Test
  void answersTooManyRequestsAboveTheLimit() throws Exception {
    when(service.draft(any()))
        .thenThrow(new TooManyRequestsException("RATE_LIMITED", "Too many attempts."));

    mockMvc
        .perform(asUser(draft("{\"brief\": \"Porta B\"}")))
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
  }

  @Test
  void answersForbiddenToAnotherOrganization() throws Exception {
    when(service.draft(any()))
        .thenThrow(new NotAllowedException("NOT_EVENT_ORGANIZATION", "Not yours."));

    mockMvc
        .perform(asUser(draft("{\"brief\": \"Porta B\"}")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("NOT_EVENT_ORGANIZATION"));
    verify(service).draft(new DraftAlertCommand(EVENT, USER, "Porta B"));
  }

  @Test
  void refusesAnAnonymousRequest() throws Exception {
    mockMvc
        .perform(draft("{\"brief\": \"Porta B\"}").with(csrf()))
        .andExpect(status().isUnauthorized());

    verifyNoInteractions(service);
  }

  private static MockHttpServletRequestBuilder draft(String body) {
    return post("/events/{eventId}/alerts/draft", EVENT)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body);
  }

  private static MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder request) {
    return request.with(jwt().jwt(token -> token.subject(USER.toString()))).with(csrf());
  }
}
