package com.crowded.core.ticket.application.service;

import com.crowded.core.shared.domain.exception.NotFoundException;
import com.crowded.core.ticket.application.dto.TicketEntryCode;
import com.crowded.core.ticket.domain.model.Ticket;
import com.crowded.core.ticket.domain.repository.EntryCodeCipher;
import com.crowded.core.ticket.domain.repository.TicketRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Gives a participant the entry code of their own ticket. The code is decrypted only to answer, and
 * it is never logged, counted or put in an error.
 */
@Service
public class TicketEntryCodeService {

  private static final Logger log = LoggerFactory.getLogger(TicketEntryCodeService.class);

  private final TicketRepository tickets;
  private final EntryCodeCipher cipher;
  private final MeterRegistry meters;

  TicketEntryCodeService(TicketRepository tickets, EntryCodeCipher cipher, MeterRegistry meters) {
    this.tickets = tickets;
    this.cipher = cipher;
    this.meters = meters;
  }

  /**
   * The entry code of {@code ticketId}, for its owner {@code userId}.
   *
   * @throws NotFoundException with {@code TICKET_NOT_FOUND} when there is no such ticket or it
   *     belongs to someone else
   */
  public TicketEntryCode entryCodeOf(UUID userId, UUID ticketId) {
    Ticket ticket =
        tickets
            .findById(ticketId)
            .orElseThrow(
                () -> new NotFoundException("TICKET_NOT_FOUND", "There is no such ticket."));
    try {
      ticket.checkEntryCodeCanBeShownTo(userId);
    } catch (NotFoundException refused) {
      count("refused");
      log.warn("User {} asked for the entry code of ticket {}: refused", userId, ticketId);
      throw refused;
    }
    TicketEntryCode code =
        new TicketEntryCode(TicketEntryCode.QR, cipher.decrypt(ticket.getEncryptedEntryCode()));
    count("shown");
    log.info("User {} read the entry code of ticket {}", userId, ticketId);
    return code;
  }

  private void count(String outcome) {
    Counter.builder("crowded.tickets.entry_code.requests")
        .description("Requests for a ticket's entry code, by outcome")
        .tag("outcome", outcome)
        .register(meters)
        .increment();
  }
}
