package com.crowded.notifications.notification.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.notifications.IntegrationTest;
import com.crowded.notifications.notification.application.dto.NotifyParticipantsCommand;
import com.crowded.notifications.notification.application.service.ParticipantNotifier;
import com.crowded.notifications.notification.domain.model.NotificationType;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Overall and per-event notification settings over HTTP, and the notifications they let through.
 * Uses the demo data (database/seed/R__demo_data.sql).
 */
@ResourceLock(IntegrationTest.SHARED_STATE)
class NotificationSettingsIT extends IntegrationTest {

  // Rock no Parque, cancelled; Bruno has a ticket.
  private static final UUID ROCK = UUID.fromString("30000000-0000-4000-8000-000000000005");
  private static final UUID ROCK_CANCELLED =
      UUID.fromString("50000000-0000-4000-8000-000000000003");
  private static final UUID BRUNOS_TICKET = UUID.fromString("40000000-0000-4000-8000-000000000005");
  private static final UUID BRUNO = UUID.fromString("10000000-0000-4000-8000-000000000012");
  private static final UUID CARLA = UUID.fromString("10000000-0000-4000-8000-000000000013");

  private static final HttpClient HTTP = HttpClient.newHttpClient();

  @LocalServerPort private int port;
  @Autowired private ParticipantNotifier notifier;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectMapper json;

  @AfterEach
  void forgetBrunosChoices() {
    jdbc.update("DELETE FROM user_notification_setting WHERE user_id = ?", BRUNO);
    jdbc.update(
        "DELETE FROM event_notification_setting WHERE event_connection_id IN"
            + " (SELECT id FROM event_connection WHERE user_id = ?)",
        BRUNO);
  }

  @Test
  void everyTypeIsOnForAParticipantWhoChangedNothing() throws Exception {
    HttpResponse<String> response = get(BRUNO);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode body = json.readTree(response.body());
    assertThat(body.get("defaults").valueStream().map(d -> d.get("type").asString()))
        .containsExactlyInAnyOrder(
            List.of(NotificationType.values()).stream().map(Enum::name).toArray(String[]::new));
    assertThat(body.get("defaults").valueStream()).allMatch(d -> d.get("enabled").asBoolean());
    assertThat(body.get("overrides").isEmpty()).isTrue();
  }

  @Test
  void aTypeTurnedOffForEveryEventIsNotNotified() throws Exception {
    HttpResponse<String> put = put(BRUNO, "{\"type\":\"OFFICIAL_CHANGE\",\"enabled\":false}");

    assertThat(put.statusCode()).as(put.body()).isEqualTo(200);
    assertThat(json.readTree(put.body()).get("enabled").asBoolean()).isFalse();
    assertThat(enabled(json.readTree(get(BRUNO).body()), "OFFICIAL_CHANGE")).isFalse();
    assertThat(notifyBruno()).isZero();
  }

  @Test
  void anEventsOwnChoiceWinsAndSurvivesAnOverallChange() throws Exception {
    HttpResponse<String> forEvent =
        put(
            BRUNO,
            "{\"type\":\"OFFICIAL_CHANGE\",\"enabled\":true,\"connectionId\":\""
                + BRUNOS_TICKET
                + "\"}");
    put(BRUNO, "{\"type\":\"OFFICIAL_CHANGE\",\"enabled\":false}");

    assertThat(forEvent.statusCode()).as(forEvent.body()).isEqualTo(200);
    JsonNode overrides = json.readTree(get(BRUNO).body()).get("overrides");
    assertThat(overrides).hasSize(1);
    assertThat(overrides.get(0).get("connectionId").asString()).isEqualTo(BRUNOS_TICKET.toString());
    assertThat(overrides.get(0).get("eventId").asString()).isEqualTo(ROCK.toString());
    assertThat(overrides.get(0).get("enabled").asBoolean()).isTrue();
    assertThat(notifyBruno()).isOne();
  }

  @Test
  void anotherParticipantsConnectionIsNotFoundAndChangesNothing() throws Exception {
    HttpResponse<String> response =
        put(
            CARLA,
            "{\"type\":\"OFFICIAL_CHANGE\",\"enabled\":false,\"connectionId\":\""
                + BRUNOS_TICKET
                + "\"}");

    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(json.readTree(response.body()).get("code").asString())
        .isEqualTo("CONNECTION_NOT_FOUND");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM event_notification_setting WHERE event_connection_id = ?",
                Long.class,
                BRUNOS_TICKET))
        .isZero();
  }

  @Test
  void aRequestWithoutATypeOrChoiceIsRefused() throws Exception {
    assertThat(put(BRUNO, "{\"enabled\":false}").statusCode()).isEqualTo(400);
    assertThat(put(BRUNO, "{\"type\":\"OFFICIAL_CHANGE\"}").statusCode()).isEqualTo(400);
    assertThat(put(BRUNO, "{\"type\":\"NOT_A_TYPE\",\"enabled\":true}").statusCode())
        .isEqualTo(400);
  }

  @Test
  void theSettingsNeedASignedInUser() throws Exception {
    HttpResponse<Void> response =
        HTTP.send(HttpRequest.newBuilder(uri()).build(), HttpResponse.BodyHandlers.discarding());

    assertThat(response.statusCode()).isEqualTo(401);
  }

  private int notifyBruno() {
    return notifier.notify(
        new NotifyParticipantsCommand(
            UUID.randomUUID(),
            NotificationType.OFFICIAL_CHANGE,
            ROCK,
            ROCK_CANCELLED,
            List.of(BRUNO)));
  }

  private static boolean enabled(JsonNode settings, String type) {
    return settings
        .get("defaults")
        .valueStream()
        .filter(d -> d.get("type").asString().equals(type))
        .findFirst()
        .orElseThrow()
        .get("enabled")
        .asBoolean();
  }

  private HttpResponse<String> get(UUID user) throws IOException, InterruptedException {
    return HTTP.send(request(user).GET().build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> put(UUID user, String body)
      throws IOException, InterruptedException {
    return HTTP.send(
        request(user)
            .header("Content-Type", "application/json")
            .PUT(HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private HttpRequest.Builder request(UUID user) {
    return HttpRequest.newBuilder(uri())
        .header("Authorization", "Bearer " + token(user, Instant.now()));
  }

  private URI uri() {
    return URI.create("http://localhost:" + port + "/notifications/settings");
  }
}
