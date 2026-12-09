package com.crowded.core.ticket;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.core.IntegrationTest;
import com.crowded.core.connection.domain.repository.ConnectionRepository;
import com.crowded.core.ticket.TicketTestData.Response;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * A participant removes a ticket: the ticket, its extraction and its entry code are deleted with
 * the connection, the participant loses the event page, the same QR code can be imported again, and
 * nobody else can remove it.
 */
@ResourceLock(IntegrationTest.SHARED_STATE)
class TicketRemovalIT extends IntegrationTest {

  private static final Instant START =
      Instant.now().plus(20, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;
  @Autowired private ConnectionRepository connections;

  private final UUID ana = UUID.randomUUID();
  private final UUID bruno = UUID.randomUUID();
  private final String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
  private final String entryCode = "QR-" + UUID.randomUUID();

  private TicketTestData data;
  private UUID event;
  private UUID ticket;

  @BeforeEach
  void importATicket() {
    data = new TicketTestData(jdbc, json, port, START);
    data.insertParticipant(ana);
    data.insertParticipant(bruno);
    event = data.insertEvent("REMOVE-" + suffix, "SCHEDULED");
    ticket = UUID.fromString(upload().body().get("ticketId").asString());
  }

  private Response upload() {
    return data.upload(token(ana), TicketPdfs.ticketOfEvent("REMOVE-" + suffix, entryCode));
  }

  private Response remove(UUID user, UUID connection) {
    return data.exchange(
        data.client()
            .delete()
            .uri("/me/connections/{id}", connection)
            .header("Authorization", "Bearer " + token(user)));
  }

  private int count(String table, String column) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM " + table + " WHERE " + column + " = ?", Integer.class, ticket);
  }

  @Test
  void deletesTheTicketItsExtractionAndItsEntryCodeWithTheConnection() {
    assertThat(count("ticket", "id")).isOne();
    assertThat(count("ticket_extraction", "ticket_id")).isOne();

    Response removed = remove(ana, ticket);

    assertThat(removed.status().value()).isEqualTo(204);
    assertThat(count("event_connection", "id")).isZero();
    assertThat(count("ticket", "id")).isZero();
    assertThat(count("ticket_extraction", "ticket_id")).isZero();
    assertThat(connections.isConnected(ana, event)).isFalse();
  }

  @Test
  void freesTheEntryCodeSoTheSameQrCodeCanBeImportedAgain() {
    remove(ana, ticket);

    Response again = upload();

    assertThat(again.status().value()).isEqualTo(200);
    assertThat(again.body().get("status").asString()).isEqualTo("CONNECTED");
    assertThat(again.body().get("ticketId").asString()).isNotEqualTo(ticket.toString());
    assertThat(connections.isConnected(ana, event)).isTrue();
  }

  @Test
  void takesTheEventPageAwayFromTheParticipant() {
    assertThat(page(ana)).isEqualTo(200);

    remove(ana, ticket);

    assertThat(page(ana)).isEqualTo(403);
  }

  @Test
  void refusesToRemoveAnotherParticipantsTicketAndAnUnknownConnection() {
    Response foreign = remove(bruno, ticket);
    Response unknown = remove(ana, UUID.randomUUID());

    for (Response refused : new Response[] {foreign, unknown}) {
      assertThat(refused.status().value()).isEqualTo(404);
      assertThat(refused.body().get("code").asString()).isEqualTo("CONNECTION_NOT_FOUND");
    }
    assertThat(count("ticket", "id")).isOne();
    assertThat(connections.isConnected(ana, event)).isTrue();
  }

  @Test
  void answersAnotherRemovalOfTheSameTicketAsMissing() {
    remove(ana, ticket);

    assertThat(remove(ana, ticket).status().value()).isEqualTo(404);
  }

  private int page(UUID user) {
    return data.exchange(
            data.client()
                .get()
                .uri("/events/{id}", event)
                .header("Authorization", "Bearer " + token(user)))
        .status()
        .value();
  }
}
