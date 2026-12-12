package com.crowded.core.ticket.api.controller;

import com.crowded.core.shared.api.controller.CurrentUser;
import com.crowded.core.ticket.api.dto.EntryCodeResponse;
import com.crowded.core.ticket.api.mapper.TicketEntryCodeApiMapper;
import com.crowded.core.ticket.application.service.TicketEntryCodeService;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** A ticket's entry code (API Outline, "Connect to an event"). */
@RestController
public class TicketEntryCodeController {

  private final TicketEntryCodeService service;
  private final TicketEntryCodeApiMapper mapper;

  TicketEntryCodeController(TicketEntryCodeService service, TicketEntryCodeApiMapper mapper) {
    this.service = service;
    this.mapper = mapper;
  }

  /**
   * The entry code of the signed-in participant's own ticket. The answer is never stored by a
   * cache.
   */
  @GetMapping("/tickets/{ticketId}/entry-code")
  public ResponseEntity<EntryCodeResponse> entryCode(
      @AuthenticationPrincipal Jwt token, @PathVariable UUID ticketId) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(mapper.toResponse(service.entryCodeOf(CurrentUser.id(token), ticketId)));
  }
}
