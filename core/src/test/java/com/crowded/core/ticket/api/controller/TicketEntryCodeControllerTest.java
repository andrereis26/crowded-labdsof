package com.crowded.core.ticket.api.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.crowded.core.shared.domain.exception.NotFoundException;
import com.crowded.core.shared.infrastructure.config.SecurityConfiguration;
import com.crowded.core.ticket.api.mapper.TicketEntryCodeApiMapperImpl;
import com.crowded.core.ticket.application.dto.TicketEntryCode;
import com.crowded.core.ticket.application.service.TicketEntryCodeService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
    controllers = TicketEntryCodeController.class,
    properties = "JWT_PUBLIC_KEY_LOCATION=file:unused.pem")
@Import({SecurityConfiguration.class, TicketEntryCodeApiMapperImpl.class})
class TicketEntryCodeControllerTest {

  private static final UUID USER = UUID.randomUUID();
  private static final UUID TICKET = UUID.randomUUID();

  @Autowired private MockMvc mockMvc;
  @MockitoBean private TicketEntryCodeService service;
  @MockitoBean private JwtDecoder jwtDecoder;

  @Test
  void givesTheCodeOfTheSignedInParticipantsTicketAndAsksCachesNotToKeepIt() throws Exception {
    when(service.entryCodeOf(USER, TICKET)).thenReturn(new TicketEntryCode("QR", "QR-123"));

    mockMvc
        .perform(
            get("/tickets/{id}/entry-code", TICKET)
                .with(jwt().jwt(token -> token.subject(USER.toString()))))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.format").value("QR"))
        .andExpect(jsonPath("$.value").value("QR-123"));
  }

  @Test
  void answersAnotherParticipantsTicketAsAProblemWithoutTheCode() throws Exception {
    when(service.entryCodeOf(USER, TICKET))
        .thenThrow(new NotFoundException("TICKET_NOT_FOUND", "There is no such ticket."));

    mockMvc
        .perform(
            get("/tickets/{id}/entry-code", TICKET)
                .with(jwt().jwt(token -> token.subject(USER.toString()))))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("TICKET_NOT_FOUND"))
        .andExpect(jsonPath("$.value").doesNotExist());
  }

  @Test
  void refusesARequestWithoutAToken() throws Exception {
    mockMvc.perform(get("/tickets/{id}/entry-code", TICKET)).andExpect(status().isUnauthorized());
    verifyNoInteractions(service);
  }
}
