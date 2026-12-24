package com.crowded.core.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.crowded.core.IntegrationTest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The audit log through the API and in the database: what an organization does to its event is
 * recorded with who and when, an administrator reads it in order, and nobody can edit or delete it,
 * not even by deleting the event.
 */
@ResourceLock(IntegrationTest.SHARED_STATE)
class AuditLogIT extends IntegrationTest {

  private static final HttpClient HTTP = HttpClient.newHttpClient();
  private static final UUID ADMIN = UUID.fromString("10000000-0000-4000-8000-000000000001");
  private static final UUID PARTICIPANT = UUID.fromString("10000000-0000-4000-8000-000000000011");

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;

  private final UUID organization = UUID.randomUUID();
  private final UUID member = UUID.randomUUID();
  private final UUID event = UUID.randomUUID();

  @BeforeEach
  void createAnEventOfAnOrganization() {
    jdbc.update(
        "INSERT INTO organization (id, name, created_at) VALUES (?, ?, now())",
        organization,
        "Auditada " + organization);
    jdbc.update(
        "INSERT INTO app_user (id, organization_id, name, email, password_hash, role, created_at)"
            + " VALUES (?, ?, 'Rita', ?, ?, 'ORGANIZATION_MEMBER', now())",
        member,
        organization,
        member + "@it.test",
        "{bcrypt}$2a$10$" + "a".repeat(53));
    Instant start = Instant.now().plus(20, ChronoUnit.DAYS);
    jdbc.update(
        "INSERT INTO event (id, organization_id, name, description, type, access_code,"
            + " start_date_time, end_date_time, status, venue_name, address, district, latitude,"
            + " longitude)"
            + " VALUES (?, ?, 'Concerto', 'Teste', 'PUBLIC', ?, ?, ?, 'SCHEDULED', 'Coliseu',"
            + " 'Porto', 'Porto', 41.146, -8.606)",
        event,
        organization,
        "AUD-" + event,
        Timestamp.from(start),
        Timestamp.from(start.plus(3, ChronoUnit.HOURS)));
  }

  @Test
  void anAdministratorReadsWhatWasDoneToAnEventInOrder() throws Exception {
    UUID incident = UUID.randomUUID();
    asOwner()
        .update(
            "INSERT INTO incident (id, event_id, summary, status, grouping_method, created_at)"
                + " VALUES (?, ?, 'Entrada Sul lotada', 'OPEN', 'AI_SIMILARITY', now())",
            incident,
            event);
    Instant before = Instant.now().minusSeconds(1);

    assertThat(
            send(
                    member,
                    "POST",
                    "/events/" + event + "/alerts",
                    "{\"type\": \"ENTRANCE_CLOSURE\", \"message\": \"Entrada Sul fechada.\"}")
                .statusCode())
        .isEqualTo(201);
    assertThat(
            send(member, "PATCH", "/incidents/" + incident, "{\"status\": \"ACKNOWLEDGED\"}")
                .statusCode())
        .isEqualTo(200);
    assertThat(
            send(member, "PATCH", "/incidents/" + incident, "{\"status\": \"RESOLVED\"}")
                .statusCode())
        .isEqualTo(200);
    assertThat(
            send(member, "POST", "/events/" + event + "/changes", "{\"type\": \"CANCELLATION\"}")
                .statusCode())
        .isEqualTo(201);

    HttpResponse<String> response = send(ADMIN, "GET", auditLog(), null);

    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode entries = json.readTree(response.body());
    assertThat(actions(entries))
        .containsExactly(
            "ALERT_SENT", "INCIDENT_ACKNOWLEDGED", "INCIDENT_RESOLVED", "EVENT_CHANGE_PUBLISHED");
    List<Instant> times = new ArrayList<>();
    for (JsonNode entry : entries) {
      assertThat(entry.get("actorId").asString()).isEqualTo(member.toString());
      times.add(Instant.parse(entry.get("occurredAt").asString()));
    }
    assertThat(times).isSorted().allSatisfy(time -> assertThat(time).isAfter(before));
    assertThat(entries.get(1).get("entityType").asString()).isEqualTo("Incident");
    assertThat(entries.get(1).get("entityId").asString()).isEqualTo(incident.toString());
    assertThat(entries.get(2).get("details").get("previousStatus").asString())
        .isEqualTo("ACKNOWLEDGED");
  }

  @Test
  void onlyAnAdministratorReadsIt() throws Exception {
    for (UUID caller : new UUID[] {PARTICIPANT, member}) {
      HttpResponse<String> refused = send(caller, "GET", auditLog(), null);

      assertThat(refused.statusCode()).isEqualTo(403);
      assertThat(json.readTree(refused.body()).get("code").asString())
          .isEqualTo("ADMINISTRATOR_ONLY");
    }
    assertThat(
            HTTP.send(
                    HttpRequest.newBuilder(uri(auditLog())).build(),
                    HttpResponse.BodyHandlers.ofString())
                .statusCode())
        .isEqualTo(401);
  }

  @Test
  void coreCannotEditOrDeleteAnEntry() throws Exception {
    send(member, "PATCH", "/events/" + event, "{\"name\": \"Concerto de Natal\"}");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE audit_log_entry SET action = 'NOTHING' WHERE event_id = ?", event))
        .isInstanceOf(DataAccessException.class)
        .hasStackTraceContaining("permission denied for table audit_log_entry");
    assertThatThrownBy(() -> jdbc.update("DELETE FROM audit_log_entry WHERE event_id = ?", event))
        .isInstanceOf(DataAccessException.class)
        .hasStackTraceContaining("permission denied for table audit_log_entry");
    for (String method : new String[] {"POST", "PUT", "PATCH", "DELETE"}) {
      assertThat(send(ADMIN, method, auditLog(), "{}").statusCode()).isEqualTo(405);
    }
    assertThat(actions(json.readTree(send(ADMIN, "GET", auditLog(), null).body())))
        .containsExactly("EVENT_UPDATED");
  }

  @Test
  void deletingTheEventKeepsItsEntriesAndAddsWhoDeletedIt() throws Exception {
    send(member, "PATCH", "/events/" + event, "{\"name\": \"Concerto de Natal\"}");

    assertThat(send(member, "DELETE", "/events/" + event, null).statusCode()).isEqualTo(204);

    JsonNode entries = json.readTree(send(ADMIN, "GET", auditLog(), null).body());
    assertThat(actions(entries)).containsExactly("EVENT_UPDATED", "EVENT_DELETED");
    assertThat(entries.get(1).get("actorId").asString()).isEqualTo(member.toString());
    assertThat(entries.get(1).get("details").get("name").asString()).isEqualTo("Concerto de Natal");
  }

  private String auditLog() {
    return "/admin/events/" + event + "/audit-log";
  }

  private static List<String> actions(JsonNode entries) {
    List<String> actions = new ArrayList<>();
    for (JsonNode entry : entries) {
      actions.add(entry.get("action").asString());
    }
    return actions;
  }

  private URI uri(String path) {
    return URI.create("http://localhost:" + port + path);
  }

  private HttpResponse<String> send(UUID user, String method, String path, String body)
      throws IOException, InterruptedException {
    return HTTP.send(
        HttpRequest.newBuilder(uri(path))
            .header("Authorization", "Bearer " + token(user))
            .header("Content-Type", "application/json")
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }
}
