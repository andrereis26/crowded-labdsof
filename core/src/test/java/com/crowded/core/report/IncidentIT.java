package com.crowded.core.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.core.IntegrationTest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The demo organization Ribeira Live handles an incident of its own event through the HTTP API: it
 * sees the reports without their reporters, acknowledges and resolves the incident, and each change
 * is audited and notified to the reporters only.
 */
@ResourceLock(IntegrationTest.SHARED_STATE)
class IncidentIT extends IntegrationTest {

  private static final HttpClient HTTP = HttpClient.newHttpClient();
  private static final UUID RIBEIRA = UUID.fromString("20000000-0000-4000-8000-000000000001");
  private static final UUID RIBEIRA_MEMBER =
      UUID.fromString("10000000-0000-4000-8000-000000000021");
  private static final UUID OTHER_MEMBER = UUID.fromString("10000000-0000-4000-8000-000000000022");

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;

  private final String queue = "incident-it-" + UUID.randomUUID();

  @BeforeEach
  void listenForNotificationRequests() {
    RabbitAdmin amqp = operatorAdmin();
    TopicExchange exchange = new TopicExchange("crowded.events", true, false);
    amqp.declareExchange(exchange);
    Queue listener = new Queue(queue, true, false, false);
    amqp.declareQueue(listener);
    amqp.declareBinding(BindingBuilder.bind(listener).to(exchange).with("notification.requested"));
  }

  @AfterEach
  void deleteTheQueue() {
    operatorAdmin().deleteQueue(queue);
  }

  @Test
  void theOrganizationSeesAcknowledgesAndResolvesAnIncidentAndItsReportersAreNotified()
      throws Exception {
    UUID event = event();
    UUID reporter = participant(event);
    UUID otherReporter = participant(event);
    UUID incident = incident(event);
    UUID crowd = report(event, reporter, incident, "CROWD_LEVEL", "'FULL'", "Muita gente.");
    report(event, otherReporter, incident, "LOST_AND_FOUND", "NULL", null);
    report(event, reporter, incident, "CROWD_LEVEL", "'HIGH'", null);

    HttpResponse<String> listed = send(RIBEIRA_MEMBER, "GET", "/events/" + event + "/incidents");
    assertThat(listed.statusCode()).isEqualTo(200);
    assertThat(listed.body()).doesNotContain(reporter.toString(), otherReporter.toString());
    JsonNode found = json.readTree(listed.body()).get(0);
    assertThat(found.get("id").asString()).isEqualTo(incident.toString());
    assertThat(found.get("status").asString()).isEqualTo("OPEN");
    assertThat(found.get("reports")).hasSize(3);
    JsonNode first = found.get("reports").get(0);
    assertThat(first.get("id").asString()).isEqualTo(crowd.toString());
    assertThat(first.get("description").asString()).isEqualTo("Muita gente.");
    assertThat(first.get("confidenceLevel").asString()).isEqualTo("HIGH");
    assertThat(first.get("hasPhoto").asBoolean()).isFalse();
    // Lost and found is never confirmed by other participants, so it shows no confidence.
    assertThat(found.get("reports").get(1).get("confidenceLevel").isNull()).isTrue();

    HttpResponse<String> acknowledged = change(RIBEIRA_MEMBER, incident, "ACKNOWLEDGED");
    assertThat(acknowledged.statusCode()).isEqualTo(200);
    assertThat(json.readTree(acknowledged.body()).get("status").asString())
        .isEqualTo("ACKNOWLEDGED");
    JsonNode request = notificationRequestOf(incident);
    assertThat(request.get("type").asString()).isEqualTo("INCIDENT_STATUS");
    assertThat(request.get("eventId").asString()).isEqualTo(event.toString());
    assertThat(request.get("userIds").valueStream().map(JsonNode::asString))
        .containsExactlyInAnyOrder(reporter.toString(), otherReporter.toString());

    assertThat(change(RIBEIRA_MEMBER, incident, "RESOLVED").statusCode()).isEqualTo(200);
    HttpResponse<String> again = change(RIBEIRA_MEMBER, incident, "RESOLVED");
    assertThat(again.statusCode()).isEqualTo(409);
    assertThat(json.readTree(again.body()).get("code").asString())
        .isEqualTo("INCIDENT_ALREADY_RESOLVED");

    assertThat(
            jdbc.queryForList(
                "SELECT action || ' ' || actor_id || ' ' || (details->>'previousStatus')"
                    + " FROM audit_log_entry WHERE entity_id = ? ORDER BY occurred_at",
                String.class,
                incident))
        .containsExactly(
            "INCIDENT_ACKNOWLEDGED " + RIBEIRA_MEMBER + " OPEN",
            "INCIDENT_RESOLVED " + RIBEIRA_MEMBER + " ACKNOWLEDGED");
  }

  @Test
  void refusesAnotherOrganizationAndChangesNothing() throws Exception {
    UUID event = event();
    UUID incident = incident(event);

    HttpResponse<String> list = send(OTHER_MEMBER, "GET", "/events/" + event + "/incidents");
    assertThat(list.statusCode()).isEqualTo(403);
    HttpResponse<String> refused = change(OTHER_MEMBER, incident, "RESOLVED");
    assertThat(refused.statusCode()).isEqualTo(403);
    assertThat(json.readTree(refused.body()).get("code").asString())
        .isEqualTo("NOT_EVENT_ORGANIZATION");
    HttpResponse<String> participant = change(participant(event), incident, "RESOLVED");
    assertThat(participant.statusCode()).isEqualTo(403);

    assertThat(
            jdbc.queryForObject(
                "SELECT status::text FROM incident WHERE id = ?", String.class, incident))
        .isEqualTo("OPEN");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM audit_log_entry WHERE entity_id = ?",
                Integer.class,
                incident))
        .isZero();
  }

  /** The request about {@code incident}; earlier tests' messages may still arrive before it. */
  private JsonNode notificationRequestOf(UUID incident) {
    Message message;
    while ((message = operatorRabbit().receive(queue, 10_000)) != null) {
      JsonNode body = json.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
      if (incident.toString().equals(body.get("causeId").asString())) {
        return body;
      }
    }
    throw new AssertionError("No notification was requested for incident " + incident);
  }

  /** A public event of Ribeira Live happening now. */
  private UUID event() {
    UUID id = UUID.randomUUID();
    String code = "I" + id.toString().replace("-", "").substring(0, 11).toUpperCase();
    asOwner()
        .update(
            "INSERT INTO event (id, organization_id, name, description, type, status,"
                + " start_date_time, end_date_time, venue_name, address, district, latitude,"
                + " longitude, capacity, access_code) VALUES (?, ?, 'Festa', 'Festa.', 'PUBLIC',"
                + " 'ONGOING', now() - interval '1 hour', now() + interval '5 hours', 'Parque',"
                + " 'Rua', 'Porto', 41.17, -8.68, 1000, ?)",
            id,
            RIBEIRA,
            code);
    return id;
  }

  /** A new participant connected to {@code event}. */
  private UUID participant(UUID event) {
    UUID id = UUID.randomUUID();
    UUID connection = UUID.randomUUID();
    asOwner()
        .update(
            "INSERT INTO app_user (id, email, password_hash, role, created_at)"
                + " VALUES (?, ?, '{bcrypt}$2a$10$aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa', 'PARTICIPANT', now())",
            id,
            id + "@example.com");
    asOwner()
        .update(
            "INSERT INTO event_connection (id, user_id, event_id, connected_at)"
                + " VALUES (?, ?, ?, now())",
            connection,
            id,
            event);
    asOwner().update("INSERT INTO access_code_connection (id) VALUES (?)", connection);
    return id;
  }

  /** An open incident, as the grouping would create it. */
  private UUID incident(UUID event) {
    UUID id = UUID.randomUUID();
    asOwner()
        .update(
            "INSERT INTO incident (id, event_id, summary, status, grouping_method, created_at)"
                + " VALUES (?, ?, 'Entrada Sul muito lotada', 'OPEN', 'AI_SIMILARITY', now())",
            id,
            event);
    return id;
  }

  private UUID report(
      UUID event, UUID reporter, UUID incident, String category, String crowd, String text) {
    UUID id = UUID.randomUUID();
    asOwner()
        .update(
            "INSERT INTO report (id, event_id, user_id, report_category_code, incident_id,"
                + " description, reported_crowd_level, reported_at, location_verified,"
                + " confidence_score, confidence_level, confidence_computed_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, "
                + crowd
                + "::crowd_level, clock_timestamp(), true, 0.9, 'HIGH', now())",
            id,
            event,
            reporter,
            category,
            incident,
            text);
    return id;
  }

  private HttpResponse<String> change(UUID user, UUID incident, String status)
      throws IOException, InterruptedException {
    return HTTP.send(
        HttpRequest.newBuilder(uri("/incidents/" + incident))
            .header("Authorization", "Bearer " + token(user))
            .header("Content-Type", "application/json")
            .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"status\":\"" + status + "\"}"))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> send(UUID user, String method, String path)
      throws IOException, InterruptedException {
    return HTTP.send(
        HttpRequest.newBuilder(uri(path))
            .header("Authorization", "Bearer " + token(user))
            .method(method, HttpRequest.BodyPublishers.noBody())
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private URI uri(String path) {
    return URI.create("http://localhost:" + port + path);
  }
}
