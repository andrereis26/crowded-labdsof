package com.crowded.core.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.core.IntegrationTest;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import javax.imageio.ImageIO;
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
 * Reports through the HTTP API, on an event of their own owned by the demo organization Ribeira
 * Live, with a participant connected to it for each test, so limits are not shared.
 */
@ResourceLock(IntegrationTest.SHARED_STATE)
class ReportIT extends IntegrationTest {

  private static final HttpClient HTTP = HttpClient.newHttpClient();
  private static final UUID RIBEIRA = UUID.fromString("20000000-0000-4000-8000-000000000001");
  private static final UUID RIBEIRA_MEMBER =
      UUID.fromString("10000000-0000-4000-8000-000000000021");
  private static final UUID OTHER_MEMBER = UUID.fromString("10000000-0000-4000-8000-000000000022");
  private static final String NEAR = "{\"latitude\":41.1701,\"longitude\":-8.6801}";
  private static final String FAR = "{\"latitude\":41.2500,\"longitude\":-8.6800}";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;

  private final String queue = "report-it-" + UUID.randomUUID();

  @BeforeEach
  void listenForSubmittedReports() {
    RabbitAdmin amqp = operatorAdmin();
    TopicExchange exchange = new TopicExchange("crowded.events", true, false);
    amqp.declareExchange(exchange);
    Queue listener = new Queue(queue, true, false, false);
    amqp.declareQueue(listener);
    amqp.declareBinding(BindingBuilder.bind(listener).to(exchange).with("report.submitted"));
  }

  @AfterEach
  void deleteTheQueue() {
    operatorAdmin().deleteQueue(queue);
  }

  @Test
  void aConnectedParticipantReportsAQueueWithAPhotoThatOnlyTheyAndTheOrganizationSee()
      throws Exception {
    UUID event = event();
    UUID reporter = participant(event);
    UUID someoneElse = participant(event);

    HttpResponse<byte[]> accepted =
        report(
            reporter,
            event,
            "{\"categoryCode\":\"QUEUE_LENGTH\",\"description\":\"A fila cresce.\","
                + "\"reportedQueuePoint\":\"Porta C\",\"reportedWaitMinutes\":30,"
                + "\"location\":"
                + NEAR
                + "}",
            png());

    assertThat(accepted.statusCode()).isEqualTo(201);
    JsonNode body = read(accepted);
    assertThat(body.get("locationVerified").asBoolean()).isTrue();
    assertThat(body.get("confirmationRequested").asBoolean()).isTrue();
    assertThat(body.has("userId")).isFalse();
    UUID report = UUID.fromString(body.get("reportId").asString());

    assertThat(photo(reporter, report).statusCode()).isEqualTo(200);
    HttpResponse<byte[]> organizer = photo(RIBEIRA_MEMBER, report);
    assertThat(organizer.statusCode()).isEqualTo(200);
    assertThat(organizer.headers().firstValue("Content-Type")).hasValue("image/png");
    assertThat(organizer.headers().firstValue("Cache-Control").orElseThrow()).contains("no-store");
    for (UUID other : new UUID[] {someoneElse, OTHER_MEMBER}) {
      HttpResponse<byte[]> refused = photo(other, report);
      assertThat(refused.statusCode()).isEqualTo(404);
      assertThat(read(refused).get("code").asString()).isEqualTo("REPORT_PHOTO_NOT_FOUND");
    }

    assertThat(
            jdbc.queryForObject(
                "SELECT confidence_level::text || ' ' || location_verified FROM report"
                    + " WHERE id = ?",
                String.class,
                report))
        .isEqualTo("LOW true");
    assertThat(submittedMessageOf(report)).doesNotContain(reporter.toString());

    // Deleting the account takes the report and its photo with it.
    asOwner().update("DELETE FROM app_user WHERE id = ?", reporter);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM report_photo WHERE report_id = ?", Integer.class, report))
        .isZero();
  }

  @Test
  void needsToBeNearTheVenueExceptForLostAndFound() throws Exception {
    UUID event = event();
    UUID reporter = participant(event);
    String problem = "{\"categoryCode\":\"ON_SITE_PROBLEM\"";

    HttpResponse<byte[]> noLocation = report(reporter, event, problem + "}", null);
    assertThat(noLocation.statusCode()).isEqualTo(400);
    assertThat(read(noLocation).get("code").asString()).isEqualTo("LOCATION_REQUIRED");
    HttpResponse<byte[]> away =
        report(reporter, event, problem + ",\"location\":" + FAR + "}", null);
    assertThat(away.statusCode()).isEqualTo(403);
    assertThat(read(away).get("code").asString()).isEqualTo("NOT_AT_VENUE");

    HttpResponse<byte[]> lost =
        report(
            reporter,
            event,
            "{\"categoryCode\":\"LOST_AND_FOUND\",\"description\":\"Carteira preta.\"}",
            null);
    assertThat(lost.statusCode()).isEqualTo(201);
    assertThat(read(lost).get("locationVerified").asBoolean()).isFalse();
    assertThat(read(lost).get("confirmationRequested").asBoolean()).isFalse();
  }

  @Test
  void refusesWhoIsNotConnectedAndFilesThatAreNotImagesWithoutStoringAnything() throws Exception {
    UUID event = event();
    UUID outsider = participant(null);
    UUID reporter = participant(event);
    String lost = "{\"categoryCode\":\"LOST_AND_FOUND\"}";

    HttpResponse<byte[]> refused = report(outsider, event, lost, null);
    assertThat(refused.statusCode()).isEqualTo(403);
    assertThat(read(refused).get("code").asString()).isEqualTo("NOT_CONNECTED");
    assertThat(report(RIBEIRA_MEMBER, event, lost, null).statusCode()).isEqualTo(403);

    HttpResponse<byte[]> gif =
        report(reporter, event, lost, "GIF89a x".getBytes(StandardCharsets.ISO_8859_1));
    assertThat(gif.statusCode()).isEqualTo(400);
    assertThat(read(gif).get("code").asString()).isEqualTo("IMAGE_TYPE_NOT_ACCEPTED");
    HttpResponse<byte[]> large = report(reporter, event, lost, new byte[5 * 1024 * 1024 + 1]);
    assertThat(read(large).get("code").asString()).isEqualTo("IMAGE_TOO_LARGE");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM report WHERE event_id = ?", Integer.class, event))
        .isZero();
  }

  @Test
  void limitsHowManyReportsAParticipantSends() throws Exception {
    UUID event = event();
    UUID reporter = participant(event);
    String lost = "{\"categoryCode\":\"LOST_AND_FOUND\"}";
    for (int i = 0; i < 10; i++) {
      assertThat(report(reporter, event, lost, null).statusCode()).isEqualTo(201);
    }

    HttpResponse<byte[]> tooMany = report(reporter, event, lost, null);

    assertThat(tooMany.statusCode()).isEqualTo(429);
    assertThat(read(tooMany).get("code").asString()).isEqualTo("RATE_LIMITED");
  }

  @Test
  void theEventPageGivesTheAppTheQueuePointsAndTheRadius() throws Exception {
    UUID event = event();
    UUID reader = participant(event);

    HttpResponse<byte[]> page =
        HTTP.send(
            HttpRequest.newBuilder(uri("/events/" + event))
                .header("Authorization", "Bearer " + token(reader))
                .build(),
            HttpResponse.BodyHandlers.ofByteArray());

    assertThat(read(page).get("queuePoints").get(0).asString()).isEqualTo("Porta C");
    assertThat(read(page).get("venueRadiusMeters").asInt()).isEqualTo(500);
  }

  /** The message of {@code report}; earlier tests' messages may still be published before it. */
  private String submittedMessageOf(UUID report) {
    Message message;
    while ((message = operatorRabbit().receive(queue, 10_000)) != null) {
      String body = new String(message.getBody(), StandardCharsets.UTF_8);
      if (body.contains(report.toString())) {
        return body;
      }
    }
    throw new AssertionError("No message was published for report " + report);
  }

  /** A public event happening now at (41.17, -8.68), with one queue point. */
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
    asOwner()
        .update(
            "INSERT INTO queue_point (id, event_id, name, position) VALUES (?, ?, 'Porta C', 0)",
            UUID.randomUUID(),
            id);
    return id;
  }

  /** A new participant, connected to {@code event} unless it is null. */
  private UUID participant(UUID event) {
    UUID id = UUID.randomUUID();
    asOwner()
        .update(
            "INSERT INTO app_user (id, email, password_hash, role, created_at)"
                + " VALUES (?, ?, '{bcrypt}$2a$10$aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa', 'PARTICIPANT', now())",
            id,
            id + "@example.com");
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

  private HttpResponse<byte[]> report(UUID user, UUID event, String report, byte[] photo)
      throws IOException, InterruptedException {
    String boundary = "crowded-" + UUID.randomUUID();
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    write(body, "--" + boundary + "\r\n");
    write(body, "Content-Disposition: form-data; name=\"report\"\r\n");
    write(body, "Content-Type: application/json\r\n\r\n");
    write(body, report);
    write(body, "\r\n");
    if (photo != null) {
      write(body, "--" + boundary + "\r\n");
      write(body, "Content-Disposition: form-data; name=\"photo\"; filename=\"p\"\r\n");
      write(body, "Content-Type: application/octet-stream\r\n\r\n");
      body.writeBytes(photo);
      write(body, "\r\n");
    }
    write(body, "--" + boundary + "--\r\n");
    return HTTP.send(
        HttpRequest.newBuilder(uri("/events/" + event + "/reports"))
            .header("Authorization", "Bearer " + token(user))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
            .build(),
        HttpResponse.BodyHandlers.ofByteArray());
  }

  private HttpResponse<byte[]> photo(UUID user, UUID report)
      throws IOException, InterruptedException {
    return HTTP.send(
        HttpRequest.newBuilder(uri("/reports/" + report + "/photo"))
            .header("Authorization", "Bearer " + token(user))
            .build(),
        HttpResponse.BodyHandlers.ofByteArray());
  }

  private static void write(ByteArrayOutputStream out, String text) {
    out.writeBytes(text.getBytes(StandardCharsets.UTF_8));
  }

  private static byte[] png() throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(32, 18, BufferedImage.TYPE_INT_RGB), "png", out);
    return out.toByteArray();
  }

  private JsonNode read(HttpResponse<byte[]> response) {
    return json.readTree(new String(response.body(), StandardCharsets.UTF_8));
  }

  private URI uri(String path) {
    return URI.create("http://localhost:" + port + path);
  }
}
