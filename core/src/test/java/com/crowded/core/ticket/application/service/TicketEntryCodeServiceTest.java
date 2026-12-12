package com.crowded.core.ticket.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.crowded.core.shared.domain.exception.NotFoundException;
import com.crowded.core.shared.domain.exception.UnavailableException;
import com.crowded.core.ticket.application.dto.TicketEntryCode;
import com.crowded.core.ticket.domain.model.EntryCodeHash;
import com.crowded.core.ticket.domain.model.ImportMethod;
import com.crowded.core.ticket.domain.model.MatchMethod;
import com.crowded.core.ticket.domain.model.Ticket;
import com.crowded.core.ticket.domain.model.TicketDetails;
import com.crowded.core.ticket.domain.repository.EntryCodeCipher;
import com.crowded.core.ticket.domain.repository.TicketRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TicketEntryCodeServiceTest {

  private static final UUID OWNER = UUID.randomUUID();
  private static final UUID TICKET = UUID.randomUUID();
  private static final String CLEAR = "QR-SECRET-123";

  private final TicketRepository tickets = mock(TicketRepository.class);
  private final EntryCodeCipher cipher = mock(EntryCodeCipher.class);
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final TicketEntryCodeService service =
      new TicketEntryCodeService(tickets, cipher, meters);

  private void ticketExists() {
    when(tickets.findById(TICKET))
        .thenReturn(
            Optional.of(
                Ticket.restore(
                    TICKET,
                    OWNER,
                    TicketDetails.NONE,
                    "encrypted",
                    new EntryCodeHash("hash"),
                    ImportMethod.PDF_UPLOAD,
                    MatchMethod.EXTRACTED_CODE)));
    when(cipher.decrypt("encrypted")).thenReturn(CLEAR);
  }

  private double count(String outcome) {
    return meters
        .get("crowded.tickets.entry_code.requests")
        .tag("outcome", outcome)
        .counter()
        .count();
  }

  @Test
  void givesTheOwnerTheDecryptedCodeAsAQrCode() {
    ticketExists();

    TicketEntryCode code = service.entryCodeOf(OWNER, TICKET);

    assertThat(code.format()).isEqualTo("QR");
    assertThat(code.value()).isEqualTo(CLEAR);
    assertThat(count("shown")).isEqualTo(1);
  }

  @Test
  void refusesAnyoneElseAsAMissingTicketWithoutDecrypting() {
    ticketExists();

    assertThatExceptionOfType(NotFoundException.class)
        .isThrownBy(() -> service.entryCodeOf(UUID.randomUUID(), TICKET))
        .satisfies(
            refused -> {
              assertThat(refused.getCode()).isEqualTo("TICKET_NOT_FOUND");
              assertThat(refused.getMessage()).doesNotContain(CLEAR);
            });
    verifyNoInteractions(cipher);
    assertThat(count("refused")).isEqualTo(1);
  }

  @Test
  void answersAnUnknownTicketTheSameAsAnotherParticipantsTicket() {
    when(tickets.findById(TICKET)).thenReturn(Optional.empty());

    assertThatExceptionOfType(NotFoundException.class)
        .isThrownBy(() -> service.entryCodeOf(OWNER, TICKET))
        .satisfies(refused -> assertThat(refused.getCode()).isEqualTo("TICKET_NOT_FOUND"));
    verifyNoInteractions(cipher);
    assertThat(count("refused")).isEqualTo(1);
  }

  @Test
  void refusesACodeThatCannotBeDecryptedAsUnavailable() {
    ticketExists();
    when(cipher.decrypt("encrypted")).thenThrow(new IllegalArgumentException("not Base64"));

    assertThatExceptionOfType(UnavailableException.class)
        .isThrownBy(() -> service.entryCodeOf(OWNER, TICKET))
        .satisfies(refused -> assertThat(refused.getCode()).isEqualTo("ENTRY_CODE_UNAVAILABLE"));
    assertThat(count("unavailable")).isEqualTo(1);
  }

  @Test
  void refusesTheCodeAsUnavailableWithoutAKey() {
    ticketExists();
    when(cipher.decrypt("encrypted"))
        .thenThrow(new UnavailableException("TICKET_IMPORT_UNAVAILABLE", "No key."));

    assertThatExceptionOfType(UnavailableException.class)
        .isThrownBy(() -> service.entryCodeOf(OWNER, TICKET))
        .satisfies(refused -> assertThat(refused.getCode()).isEqualTo("ENTRY_CODE_UNAVAILABLE"));
  }

  @Test
  void theCodeNeverShowsInTheTextOfTheResult() {
    assertThat(new TicketEntryCode("QR", CLEAR).toString()).doesNotContain(CLEAR);
  }
}
