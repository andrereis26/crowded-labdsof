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
 * The demo organization Ribeira Live marks a report of its event as helpful through the HTTP API:
 * only the reporter is notified, with the incident's resolution and the alert's reach, and each
 * participant's history shows only their own reports and answers.
 */
@ResourceLock(IntegrationTest.SHARED_STATE)
class RecognitionIT extends IntegrationTest {

  private static final HttpClient HTTP = HttpClient.newHttpClient();
  private static final UUID RIBEIRA = UUID.fromString("20000000-0000-4000-8000-000000000001");
  private static final UUID RIBEIRA_MEMBER =
      UUID.fromString("10000000-0000-4000-8000-000000000021");
  private static final UUID OTHER_MEMBER = UUID.fromString("10000000-0000-4000-8000-000000000022");

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;

  private final String queue = "recognition-it-" + UUID.randomUUID();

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
  void theOrganizationMarksAReportHelpfulAndOnlyItsReporterIsToldWhatItLedTo() throws Exception {
    UUID event = event();
    UUID reporter = participant(event);
    UUID confirmer = participant(event);
    UUID incident = incident(event);
    UUID report = report(event, reporter, incident, "Fila enorme na Porta C.");
    confirmation(report, confirmer);
    alert(event, incident, 120);
    assertThat(
            send(RIBEIRA_MEMBER, "PATCH", "/incidents/" + incident, "{\"status\":\"RESOLVED\"}")
                .statusCode())
        .isEqualTo(200);

    HttpResponse<String> marked = send(OTHER_MEMBER, "POST", helpful(report), null);
    assertThat(marked.statusCode()).isEqualTo(403);
    assertThat(send(reporter, "POST", helpful(report), null).statusCode()).isEqualTo(403);

    marked = send(RIBEIRA_MEMBER, "POST", helpful(report), null);
    assertThat(marked.statusCode()).isEqualTo(201);
    assertThat(marked.body()).doesNotContain(reporter.toString());
    JsonNode recognition = json.readTree(marked.body());
    assertThat(recognition.get("impact").asString()).isEqualTo("INCIDENT_RESOLVED");
    assertThat(recognition.get("reachedUsers").asInt()).isEqualTo(120);
    String recognitionId = recognition.get("recognitionId").asString();

    JsonNode request = notificationRequestOf(recognitionId);
    assertThat(request.get("type").asString()).isEqualTo("RECOGNITION");
    assertThat(request.get("eventId").asString()).isEqualTo(event.toString());
    assertThat(request.get("userIds").valueStream().map(JsonNode::asString))
        .containsExactly(reporter.toString());

    HttpResponse<String> again = send(RIBEIRA_MEMBER, "POST", helpful(report), null);
    assertThat(again.statusCode()).isEqualTo(409);
    assertThat(json.readTree(again.body()).get("code").asString()).isEqualTo("ALREADY_RECOGNIZED");
    assertThat(
            jdbc.queryForList(
                "SELECT action || ' ' || actor_id || ' ' || (details->>'impact')"
                    + " FROM audit_log_entry WHERE entity_id = ?::uuid",
                String.class,
                recognitionId))
        .containsExactly("REPORT_MARKED_HELPFUL " + RIBEIRA_MEMBER + " INCIDENT_RESOLVED");

    JsonNode listed =
        json.readTree(send(RIBEIRA_MEMBER, "GET", "/events/" + event + "/incidents", null).body());
    assertThat(listed.get(0).get("reports").get(0).get("helpful").asBoolean()).isTrue();

    HttpResponse<String> history = send(reporter, "GET", "/me/contributions", null);
    assertThat(history.statusCode()).isEqualTo(200);
    assertThat(history.body()).doesNotContain(confirmer.toString());
    JsonNode own = json.readTree(history.body());
    assertThat(own).hasSize(1);
    assertThat(own.get(0).get("type").asString()).isEqualTo("REPORT");
    assertThat(own.get(0).get("description").asString()).isEqualTo("Fila enorme na Porta C.");
    assertThat(own.get(0).get("eventName").asString()).isEqualTo("Festa");
    assertThat(own.get(0).get("confirmedBy").asInt()).isEqualTo(1);
    assertThat(own.get(0).get("incidentStatus").asString()).isEqualTo("RESOLVED");
    assertThat(own.get(0).get("recognition").get("id").asString()).isEqualTo(recognitionId);
    assertThat(own.get(0).get("recognition").get("resolvedAfterMinutes").asLong())
        .isGreaterThanOrEqualTo(0);

    JsonNode answered = json.readTree(send(confirmer, "GET", "/me/contributions", null).body());
    assertThat(answered).hasSize(1);
    assertThat(answered.get(0).get("type").asString()).isEqualTo("CONFIRMATION");
    assertThat(answered.get(0).get("reportId").asString()).isEqualTo(report.toString());
    assertThat(answered.get(0).get("answer").asString()).isEqualTo("YES");
    // Someone else's words and recognition stay theirs.
    assertThat(answered.get(0).get("description").isNull()).isTrue();
    assertThat(answered.get(0).get("recognition").isNull()).isTrue();
  }

  @Test
  void aReportInNoIncidentIsJustHelpful() throws Exception {
    UUID event = event();
    UUID report = report(event, participant(event), null, null);

    HttpResponse<String> marked = send(RIBEIRA_MEMBER, "POST", helpful(report), null);

    assertThat(marked.statusCode()).isEqualTo(201);
    assertThat(json.readTree(marked.body()).get("impact").asString()).isEqualTo("HELPFUL");
    assertThat(json.readTree(marked.body()).get("reachedUsers").isNull()).isTrue();
    assertThat(send(RIBEIRA_MEMBER, "POST", helpful(UUID.randomUUID()), null).statusCode())
        .isEqualTo(404);
  }

  /** The request about {@code recognition}; earlier tests' messages may still arrive before it. */
  private JsonNode notificationRequestOf(String recognition) {
    Message message;
    while ((message = operatorRabbit().receive(queue, 10_000)) != null) {
      JsonNode body = json.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
      if (recognition.equals(body.get("causeId").asString())) {
        return body;
      }
    }
    throw new AssertionError("No notification was requested for recognition " + recognition);
  }

  private static String helpful(UUID report) {
    return "/reports/" + report + "/helpful";
  }

  /** A public event of Ribeira Live happening now. */
  private UUID event() {
    UUID id = UUID.randomUUID();
    String code = "R" + id.toString().replace("-", "").substring(0, 11).toUpperCase();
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

  private UUID incident(UUID event) {
    UUID id = UUID.randomUUID();
    asOwner()
        .update(
            "INSERT INTO incident (id, event_id, summary, status, grouping_method, created_at)"
                + " VALUES (?, ?, 'Fila na Porta C', 'OPEN', 'AI_SIMILARITY', now())",
            id,
            event);
    return id;
  }

  private UUID report(UUID event, UUID reporter, UUID incident, String text) {
    UUID id = UUID.randomUUID();
    asOwner()
        .update(
            "INSERT INTO report (id, event_id, user_id, report_category_code, incident_id,"
                + " description, reported_at, location_verified, confidence_score,"
                + " confidence_level, confidence_computed_at)"
                + " VALUES (?, ?, ?, 'ON_SITE_PROBLEM', ?, ?, now(), true, 0.0, 'LOW', now())",
            id,
            event,
            reporter,
            incident,
            text);
    return id;
  }

  private void confirmation(UUID report, UUID user) {
    asOwner()
        .update(
            "INSERT INTO confirmation (id, report_id, user_id, answer, answered_at,"
                + " location_verified) VALUES (?, ?, ?, 'YES', now(), true)",
            UUID.randomUUID(),
            report,
            user);
  }

  private void alert(UUID event, UUID incident, int recipients) {
    asOwner()
        .update(
            "INSERT INTO alert (id, event_id, organization_id, incident_id, type, severity,"
                + " message, status, sent_at, recipients_count) VALUES (?, ?, ?, ?,"
                + " 'ENTRANCE_CLOSURE', 'WARNING', 'Usem a Porta B.', 'SENT', now(), ?)",
            UUID.randomUUID(),
            event,
            RIBEIRA,
            incident,
            recipients);
  }

  private HttpResponse<String> send(UUID user, String method, String path, String body)
      throws IOException, InterruptedException {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(uri(path)).header("Authorization", "Bearer " + token(user));
    if (body == null) {
      request.method(method, HttpRequest.BodyPublishers.noBody());
    } else {
      request
          .header("Content-Type", "application/json")
          .method(method, HttpRequest.BodyPublishers.ofString(body));
    }
    return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private URI uri(String path) {
    return URI.create("http://localhost:" + port + path);
  }
}
