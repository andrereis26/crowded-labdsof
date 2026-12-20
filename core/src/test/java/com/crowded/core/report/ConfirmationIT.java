package com.crowded.core.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.core.IntegrationTest;
import com.crowded.core.report.application.service.ConfidenceService;
import com.crowded.core.report.application.service.ConfirmationSampler;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
 * Confirmation prompts and answers through the HTTP API, on an event of their own owned by the demo
 * organization Ribeira Live, with participants created for each test.
 */
@ResourceLock(IntegrationTest.SHARED_STATE)
class ConfirmationIT extends IntegrationTest {

  private static final HttpClient HTTP = HttpClient.newHttpClient();
  private static final UUID RIBEIRA = UUID.fromString("20000000-0000-4000-8000-000000000001");
  private static final UUID RIBEIRA_MEMBER =
      UUID.fromString("10000000-0000-4000-8000-000000000021");
  private static final String NEAR = "{\"latitude\":41.1701,\"longitude\":-8.6801}";
  private static final String FAR = "{\"latitude\":41.2500,\"longitude\":-8.6800}";
  private static final String QUEUE =
      "{\"categoryCode\":\"QUEUE_LENGTH\",\"description\":\"Muita gente.\","
          + "\"reportedQueuePoint\":\"Porta C\",\"reportedWaitMinutes\":30,"
          + "\"location\":"
          + NEAR
          + "}";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;
  @Autowired private ConfirmationSampler sampler;
  @Autowired private ConfidenceService confidence;

  private final String queue = "confirmation-it-" + UUID.randomUUID();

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
  void asksOnlyWhoMayAnswerAndRecordsOneAnswerFromNearTheVenue() throws Exception {
    UUID event = event();
    UUID reporter = participant(event, true);
    UUID first = participant(event, true);
    UUID second = participant(event, true);
    UUID withoutConsent = participant(event, false);
    UUID optedOut = participant(event, true);
    asOwner()
        .update(
            "INSERT INTO user_notification_setting (id, user_id, type, enabled)"
                + " VALUES (?, ?, 'CONFIRMATION_REQUEST', false)",
            UUID.randomUUID(),
            optedOut);
    UUID askedRecently = participant(event, true);
    asOwner()
        .update(
            "UPDATE event_connection SET last_prompted_at = now() - interval '5 minutes'"
                + " WHERE user_id = ?",
            askedRecently);

    UUID report = submit(reporter, event, QUEUE);

    assertThat(asked(report)).containsExactlyInAnyOrder(first, second);
    String message = notificationRequestOf(report);
    assertThat(message)
        .contains("CONFIRMATION_REQUEST", first.toString(), second.toString())
        .doesNotContain(reporter.toString());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM event_connection WHERE user_id = ?"
                    + " AND last_prompted_at > now() - interval '1 minute'",
                Integer.class,
                first))
        .isOne();

    HttpResponse<byte[]> prompt = get(first, "/reports/" + report + "/confirmation");
    assertThat(prompt.statusCode()).isEqualTo(200);
    assertThat(read(prompt).get("categoryCode").asString()).isEqualTo("QUEUE_LENGTH");
    assertThat(read(prompt).get("reportedQueuePoint").asString()).isEqualTo("Porta C");
    assertThat(read(prompt).get("answer").isNull()).isTrue();
    assertThat(read(prompt).has("description")).isFalse();
    assertThat(get(withoutConsent, "/reports/" + report + "/confirmation").statusCode())
        .isEqualTo(404);

    assertThat(answer(first, report, "YES", NEAR).statusCode()).isEqualTo(204);
    refused(answer(first, report, "NO", NEAR), 409, "ALREADY_ANSWERED");
    refused(answer(reporter, report, "YES", NEAR), 403, "OWN_REPORT");
    refused(answer(withoutConsent, report, "YES", NEAR), 403, "NOT_ASKED");
    refused(answer(second, report, "YES", FAR), 403, "NOT_AT_VENUE");
    refused(answer(second, report, "YES", null), 400, "LOCATION_REQUIRED");

    assertThat(
            jdbc.queryForObject(
                "SELECT answer::text || ' ' || location_verified FROM confirmation"
                    + " WHERE report_id = ?",
                String.class,
                report))
        .isEqualTo("YES true");
    assertThat(read(get(first, "/reports/" + report + "/confirmation")).get("answer").asString())
        .isEqualTo("YES");
  }

  @Test
  void asksNobodyAboutALostItem() throws Exception {
    UUID event = event();
    UUID reporter = participant(event, true);
    participant(event, true);

    UUID report = submit(reporter, event, "{\"categoryCode\":\"LOST_AND_FOUND\"}");

    assertThat(asked(report)).isEmpty();
  }

  @Test
  void asksMoreLaterWhileAnswersAreMissingAndStopsWhenThereAreEnough() throws Exception {
    UUID event = event();
    asOwner().update("UPDATE event SET high_confidence_answers = 2 WHERE id = ?", event);
    UUID reporter = participant(event, true);
    UUID first = participant(event, true);
    UUID report = submit(reporter, event, QUEUE);
    assertThat(asked(report)).containsExactly(first);

    UUID latecomer = participant(event, true);
    sampler.topUp();
    assertThat(asked(report)).containsExactlyInAnyOrder(first, latecomer);

    for (UUID answered : List.of(first, latecomer)) {
      assertThat(answer(answered, report, "YES", NEAR).statusCode()).isEqualTo(204);
    }
    participant(event, true);
    sampler.topUp();
    assertThat(asked(report)).hasSize(2);
  }

  @Test
  void showsAReportAsAnEstimateOnceEnoughParticipantsConfirmedItAndNeverBefore() throws Exception {
    UUID event = event();
    UUID reporter = participant(event, true);
    UUID first = participant(event, true);
    UUID second = participant(event, true);
    UUID third = participant(event, true);
    UUID report = submit(reporter, event, QUEUE);

    assertThat(estimatesOf(reporter, event)).isEmpty();
    assertThat(answer(first, report, "YES", NEAR).statusCode()).isEqualTo(204);
    assertThat(answer(second, report, "YES", NEAR).statusCode()).isEqualTo(204);
    assertThat(levelOf(report)).isEqualTo("LOW");
    assertThat(estimatesOf(reporter, event)).isEmpty();

    assertThat(answer(third, report, "YES", NEAR).statusCode()).isEqualTo(204);
    assertThat(levelOf(report)).isEqualTo("MEDIUM");
    JsonNode estimates = estimatesOf(reporter, event);
    assertThat(estimates).hasSize(1);
    JsonNode estimate = estimates.get(0);
    assertThat(estimate.get("categoryCode").asString()).isEqualTo("QUEUE_LENGTH");
    assertThat(estimate.get("reportedQueuePoint").asString()).isEqualTo("Porta C");
    assertThat(estimate.get("reportedWaitMinutes").asInt()).isEqualTo(30);
    assertThat(estimate.get("confidenceLevel").asString()).isEqualTo("MEDIUM");
    assertThat(estimate.get("confirmations").get("yes").asInt()).isEqualTo(3);
    assertThat(estimate.get("confirmations").get("no").asInt()).isZero();
    assertThat(estimate.get("provenance").get("sourceType").asString())
        .isEqualTo("PARTICIPANT_ESTIMATE");
    assertThat(estimate.has("description")).isFalse();

    // The confidence fades with time: a report left alone for hours is Low again.
    asOwner()
        .update(
            "UPDATE confirmation SET answered_at = now() - interval '5 hours' WHERE report_id = ?",
            report);
    confidence.decay();
    assertThat(levelOf(report)).isEqualTo("LOW");
    assertThat(estimatesOf(reporter, event)).isEmpty();
  }

  @Test
  void neverShowsAReportOfAPersonalCategoryAsAnEstimate() throws Exception {
    UUID event = event();
    UUID reporter = participant(event, true);
    UUID report =
        submit(
            reporter,
            event,
            "{\"categoryCode\":\"LOST_AND_FOUND\",\"description\":\"Um casaco.\"}");
    asOwner()
        .update(
            "UPDATE report SET confidence_level = 'HIGH', confidence_score = 1 WHERE id = ?",
            report);

    assertThat(estimatesOf(reporter, event)).isEmpty();
  }

  @Test
  void showsNoWaitingTimeForAQueueEstimateReportedWithoutOne() throws Exception {
    UUID event = event();
    UUID reporter = participant(event, true);
    UUID report = submit(reporter, event, QUEUE.replace("\"reportedWaitMinutes\":30,", ""));
    asOwner()
        .update(
            "UPDATE report SET confidence_level = 'HIGH', confidence_score = 1 WHERE id = ?",
            report);

    JsonNode estimate = estimatesOf(reporter, event).get(0);
    assertThat(estimate.get("reportedQueuePoint").asString()).isEqualTo("Porta C");
    assertThat(estimate.get("reportedWaitMinutes").isNull()).isTrue();
  }

  @Test
  void limitsHowManyAnswersAParticipantSends() throws Exception {
    UUID event = event();
    UUID reporter = participant(event, true);
    UUID answerer = participant(event, true);
    UUID report = submit(reporter, event, QUEUE);

    // Refused answers count too, so retrying cannot get around the hourly limit of 30.
    assertThat(answer(answerer, report, "YES", NEAR).statusCode()).isEqualTo(204);
    for (int i = 1; i < 30; i++) {
      refused(answer(answerer, report, "NO", NEAR), 409, "ALREADY_ANSWERED");
    }

    refused(answer(answerer, report, "NO", NEAR), 429, "RATE_LIMITED");
  }

  private String levelOf(UUID report) {
    return jdbc.queryForObject(
        "SELECT confidence_level::text FROM report WHERE id = ?", String.class, report);
  }

  private JsonNode estimatesOf(UUID user, UUID event) throws Exception {
    HttpResponse<byte[]> page = get(user, "/events/" + event);
    assertThat(page.statusCode()).isEqualTo(200);
    return read(page).get("estimates");
  }

  @Test
  void aParticipantGrantsAndWithdrawsLocationConsent() throws Exception {
    UUID participant = participant(null, false);

    HttpResponse<byte[]> granted = consent(participant, true);
    assertThat(granted.statusCode()).isEqualTo(200);
    assertThat(read(granted).get("granted").asBoolean()).isTrue();
    assertThat(read(get(participant, "/me")).get("locationConsentGranted").asBoolean()).isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT location_consent_changed_at IS NOT NULL FROM app_user WHERE id = ?",
                Boolean.class,
                participant))
        .isTrue();

    assertThat(read(consent(participant, false)).get("granted").asBoolean()).isFalse();
    assertThat(read(get(participant, "/me")).get("locationConsentGranted").asBoolean()).isFalse();
    refused(consent(RIBEIRA_MEMBER, true), 403, "PARTICIPANTS_ONLY");
  }

  /** The request of {@code report}; earlier tests' messages may still be published before it. */
  private String notificationRequestOf(UUID report) {
    Message message;
    while ((message = operatorRabbit().receive(queue, 10_000)) != null) {
      String body = new String(message.getBody(), StandardCharsets.UTF_8);
      if (body.contains(report.toString())) {
        return body;
      }
    }
    throw new AssertionError("No notification was requested for report " + report);
  }

  private List<UUID> asked(UUID report) {
    return jdbc.queryForList(
        "SELECT user_id FROM confirmation_prompt WHERE report_id = ?", UUID.class, report);
  }

  /** A public event happening now at (41.17, -8.68), with one queue point. */
  private UUID event() {
    UUID id = UUID.randomUUID();
    String code = "C" + id.toString().replace("-", "").substring(0, 11).toUpperCase();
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
    asOwner()
        .update(
            "INSERT INTO queue_point (id, event_id, name, position) VALUES (?, ?, 'Porta C', 0)",
            UUID.randomUUID(),
            id);
    return id;
  }

  /** A new participant, with or without location consent, connected to {@code event} if any. */
  private UUID participant(UUID event, boolean consent) {
    UUID id = UUID.randomUUID();
    asOwner()
        .update(
            "INSERT INTO app_user (id, email, password_hash, role, created_at,"
                + " location_consent_granted, location_consent_changed_at)"
                + " VALUES (?, ?, '{bcrypt}$2a$10$aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa', 'PARTICIPANT', now(), ?, now())",
            id,
            id + "@example.com",
            consent);
    if (event != null) {
      UUID connection = UUID.randomUUID();
      asOwner()
          .update(
              "INSERT INTO event_connection (id, user_id, event_id, connected_at)"
                  + " VALUES (?, ?, ?, now())",
              connection,
              id,
              event);
      asOwner().update("INSERT INTO access_code_connection (id) VALUES (?)", connection);
    }
    return id;
  }

  private UUID submit(UUID user, UUID event, String report)
      throws IOException, InterruptedException {
    String boundary = "crowded-" + UUID.randomUUID();
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    write(body, "--" + boundary + "\r\n");
    write(body, "Content-Disposition: form-data; name=\"report\"\r\n");
    write(body, "Content-Type: application/json\r\n\r\n");
    write(body, report + "\r\n");
    write(body, "--" + boundary + "--\r\n");
    HttpResponse<byte[]> response =
        HTTP.send(
            HttpRequest.newBuilder(uri("/events/" + event + "/reports"))
                .header("Authorization", "Bearer " + token(user))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build(),
            HttpResponse.BodyHandlers.ofByteArray());
    assertThat(response.statusCode()).isEqualTo(201);
    return UUID.fromString(read(response).get("reportId").asString());
  }

  private HttpResponse<byte[]> answer(UUID user, UUID report, String answer, String location)
      throws IOException, InterruptedException {
    String body =
        "{\"answer\":\""
            + answer
            + "\""
            + (location == null ? "" : ",\"location\":" + location)
            + "}";
    return send(user, "/reports/" + report + "/confirmation", body);
  }

  private HttpResponse<byte[]> consent(UUID user, boolean granted)
      throws IOException, InterruptedException {
    return send(user, "/me/location-consent", "{\"granted\":" + granted + "}");
  }

  private HttpResponse<byte[]> send(UUID user, String path, String body)
      throws IOException, InterruptedException {
    return HTTP.send(
        HttpRequest.newBuilder(uri(path))
            .header("Authorization", "Bearer " + token(user))
            .header("Content-Type", "application/json")
            .PUT(HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofByteArray());
  }

  private HttpResponse<byte[]> get(UUID user, String path)
      throws IOException, InterruptedException {
    return HTTP.send(
        HttpRequest.newBuilder(uri(path)).header("Authorization", "Bearer " + token(user)).build(),
        HttpResponse.BodyHandlers.ofByteArray());
  }

  private void refused(HttpResponse<byte[]> response, int status, String code) {
    assertThat(response.statusCode()).isEqualTo(status);
    assertThat(read(response).get("code").asString()).isEqualTo(code);
  }

  private static void write(ByteArrayOutputStream out, String text) {
    out.writeBytes(text.getBytes(StandardCharsets.UTF_8));
  }

  private JsonNode read(HttpResponse<byte[]> response) {
    return json.readTree(new String(response.body(), StandardCharsets.UTF_8));
  }

  private URI uri(String path) {
    return URI.create("http://localhost:" + port + path);
  }
}
