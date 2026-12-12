package com.crowded.core.ticket;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.core.IntegrationTest;
import com.crowded.core.ticket.TicketTestData.Response;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * A participant reads the entry code of their own ticket and nobody else does. The code is stored
 * encrypted and never reaches the logs.
 */
@ExtendWith(OutputCaptureExtension.class)
@ResourceLock(IntegrationTest.SHARED_STATE)
class TicketEntryCodeIT extends IntegrationTest {

  private static final Instant START =
      Instant.now().plus(20, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;

  private final UUID ana = UUID.randomUUID();
  private final UUID bruno = UUID.randomUUID();
  private final String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
  private final String entryCode = "QR-" + UUID.randomUUID();

  private TicketTestData data;
  private UUID ticket;

  @BeforeEach
  void importATicket() {
    data = new TicketTestData(jdbc, json, port, START);
    data.insertParticipant(ana);
    data.insertParticipant(bruno);
    data.insertEvent("CODE-" + suffix, "SCHEDULED");
    ticket =
        UUID.fromString(
            data.upload(token(ana), TicketPdfs.ticketOfEvent("CODE-" + suffix, entryCode))
                .body()
                .get("ticketId")
                .asString());
  }

  private Response read(UUID user, UUID ticketId) {
    return data.exchange(
        data.client()
            .get()
            .uri("/tickets/{id}/entry-code", ticketId)
            .header("Authorization", "Bearer " + token(user)));
  }

  @Test
  void givesTheOwnerTheCodeThatWasImported() {
    Response response = read(ana, ticket);

    assertThat(response.status().value()).isEqualTo(200);
    assertThat(response.body().get("format").asString()).isEqualTo("QR");
    assertThat(response.body().get("value").asString()).isEqualTo(entryCode);
  }

  @Test
  void keepsTheCodeEncryptedInTheDatabase() {
    byte[] stored =
        jdbc.queryForObject("SELECT entry_code FROM ticket WHERE id = ?", byte[].class, ticket);

    assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1))
        .doesNotContain(entryCode);
  }

  @Test
  void refusesAnotherParticipantAndAnUnknownTicketTheSameWayWithoutTheCode() {
    Response foreign = read(bruno, ticket);
    Response unknown = read(ana, UUID.randomUUID());

    for (Response refused : new Response[] {foreign, unknown}) {
      assertThat(refused.status().value()).isEqualTo(404);
      assertThat(refused.body().get("code").asString()).isEqualTo("TICKET_NOT_FOUND");
      assertThat(refused.body().toString()).doesNotContain(entryCode);
    }
  }

  @Test
  void answersACodeStoredWithoutTheKeyAsUnavailable() {
    jdbc.update(
        "UPDATE ticket SET entry_code = ? WHERE id = ?",
        "DEMO-MARG-0001".getBytes(java.nio.charset.StandardCharsets.UTF_8),
        ticket);

    Response response = read(ana, ticket);

    assertThat(response.status().value()).isEqualTo(503);
    assertThat(response.body().get("code").asString()).isEqualTo("ENTRY_CODE_UNAVAILABLE");
  }

  @Test
  void refusesARequestWithoutASession() {
    Response response = data.exchange(data.client().get().uri("/tickets/{id}/entry-code", ticket));

    assertThat(response.status().value()).isEqualTo(401);
  }

  @Test
  void neverWritesTheCodeToTheLogs(CapturedOutput output) {
    read(ana, ticket);
    read(bruno, ticket);

    assertThat(output.getAll()).doesNotContain(entryCode);
  }
}
