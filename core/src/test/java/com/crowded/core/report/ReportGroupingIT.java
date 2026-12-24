package com.crowded.core.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.core.IntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Jobs' grouped reports become incidents that the demo organization Ribeira Live sees and splits,
 * on an event of its own.
 */
@ResourceLock(IntegrationTest.SHARED_STATE)
class ReportGroupingIT extends IntegrationTest {

  private static final HttpClient HTTP = HttpClient.newHttpClient();
  private static final UUID RIBEIRA = UUID.fromString("20000000-0000-4000-8000-000000000001");
  private static final UUID RIBEIRA_MEMBER =
      UUID.fromString("10000000-0000-4000-8000-000000000021");
  private static final UUID OTHER_MEMBER = UUID.fromString("10000000-0000-4000-8000-000000000022");
  private static final UUID REPORTER = UUID.fromString("10000000-0000-4000-8000-000000000012");

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;

  @Test
  void groupsReportsOnceAddsLaterOnesAndSplitsTheWrongOne() throws Exception {
    UUID event = event();
    UUID first = report(event);
    UUID second = report(event);

    publish(event, "AI_SIMILARITY", "Fila longa na Porta C", first, second);
    UUID incident = awaitIncidentOf(second);
    assertThat(incidentOf(first)).isEqualTo(incident);

    // The same message again changes nothing; a later report joins the same incident.
    publish(event, "AI_SIMILARITY", "Fila longa na Porta C", first, second);
    UUID third = report(event);
    publish(event, "CATEGORY_TIME_WINDOW", null, first, third);
    assertThat(awaitIncidentOf(third)).isEqualTo(incident);
    JsonNode listed = incidents(event);
    assertThat(listed).hasSize(1);
    assertThat(listed.get(0).get("summary").asString()).isEqualTo("Fila longa na Porta C");
    assertThat(listed.get(0).get("groupingMethod").asString()).isEqualTo("AI_SIMILARITY");
    assertThat(listed.get(0).get("status").asString()).isEqualTo("OPEN");
    assertThat(listed.get(0).get("reports")).hasSize(3);

    assertThat(split(OTHER_MEMBER, incident, third).statusCode()).isEqualTo(403);
    assertThat(incidentOf(third)).isEqualTo(incident);
    HttpResponse<String> split = split(RIBEIRA_MEMBER, incident, third);
    assertThat(split.statusCode()).isEqualTo(201);
    UUID separate = UUID.fromString(json.readTree(split.body()).get("incidentId").asString());
    assertThat(incidentOf(third)).isEqualTo(separate).isNotEqualTo(incident);
    assertThat(
            jdbc.queryForMap(
                "SELECT summary, status::text AS status, grouping_method::text AS method"
                    + " FROM incident WHERE id = ?",
                separate))
        .isEqualTo(Map.of("summary", "Fila: Porta C", "status", "OPEN", "method", "MANUAL_SPLIT"));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM audit_log_entry"
                    + " WHERE entity_id = ? AND action = 'INCIDENT_SPLIT'",
                Integer.class,
                incident))
        .isOne();

    // The original message, delivered once more, does not undo the split.
    publish(event, "CATEGORY_TIME_WINDOW", null, first, third);
    UUID last = report(event);
    publish(event, "CATEGORY_TIME_WINDOW", null, last);
    awaitIncidentOf(last);
    assertThat(incidentOf(third)).isEqualTo(separate);
  }

  private void publish(UUID event, String method, String summary, UUID... reports) {
    String body =
        json.writeValueAsString(
            new Grouped(
                UUID.randomUUID(), event, method, List.of(new Group(List.of(reports), summary))));
    operatorRabbit()
        .send(
            "crowded.events",
            "reports.grouped",
            MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .build());
  }

  /** The message as Jobs writes it. */
  private record Grouped(UUID messageId, UUID eventId, String groupingMethod, List<Group> groups) {}

  private record Group(List<UUID> reportIds, String summary) {}

  private UUID awaitIncidentOf(UUID report) throws InterruptedException {
    Instant giveUp = Instant.now().plus(Duration.ofSeconds(20));
    while (Instant.now().isBefore(giveUp)) {
      UUID incident = incidentOf(report);
      if (incident != null) {
        return incident;
      }
      Thread.sleep(100);
    }
    throw new AssertionError("Report " + report + " was never grouped");
  }

  private UUID incidentOf(UUID report) {
    return jdbc.queryForObject("SELECT incident_id FROM report WHERE id = ?", UUID.class, report);
  }

  private UUID event() {
    UUID id = UUID.randomUUID();
    asOwner()
        .update(
            "INSERT INTO event (id, organization_id, name, description, type, status,"
                + " start_date_time, end_date_time, venue_name, address, district, latitude,"
                + " longitude, capacity, access_code) VALUES (?, ?, 'Festa', 'Festa.', 'PUBLIC',"
                + " 'ONGOING', now() - interval '1 hour', now() + interval '5 hours', 'Parque',"
                + " 'Rua', 'Porto', 41.17, -8.68, 1000, ?)",
            id,
            RIBEIRA,
            "G" + id.toString().replace("-", "").substring(0, 11).toUpperCase());
    return id;
  }

  private UUID report(UUID event) {
    UUID id = UUID.randomUUID();
    asOwner()
        .update(
            "INSERT INTO report (id, event_id, user_id, report_category_code,"
                + " reported_queue_point, reported_wait_minutes, reported_at, location_verified,"
                + " confidence_score, confidence_level, confidence_computed_at)"
                + " VALUES (?, ?, ?, 'QUEUE_LENGTH', 'Porta C', 20, clock_timestamp(), true, 0.5,"
                + " 'MEDIUM', now())",
            id,
            event,
            REPORTER);
    return id;
  }

  private JsonNode incidents(UUID event) throws Exception {
    HttpResponse<String> response =
        HTTP.send(
            HttpRequest.newBuilder(uri("/events/" + event + "/incidents"))
                .header("Authorization", "Bearer " + token(RIBEIRA_MEMBER))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).isEqualTo(200);
    return json.readTree(response.body());
  }

  private HttpResponse<String> split(UUID user, UUID incident, UUID report) throws Exception {
    return HTTP.send(
        HttpRequest.newBuilder(uri("/incidents/" + incident + "/split"))
            .header("Authorization", "Bearer " + token(user))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"reportIds\":[\"" + report + "\"]}"))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private URI uri(String path) {
    return URI.create("http://localhost:" + port + path);
  }
}
