package com.crowded.notifications.notification.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.notifications.IntegrationTest;
import com.crowded.notifications.notification.application.dto.NotifyParticipantsCommand;
import com.crowded.notifications.notification.application.service.ParticipantNotifier;
import com.crowded.notifications.notification.domain.model.NotificationType;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Registering the mobile app for push over HTTP, and the pushes Notifications then sends through
 * the stand-in FCM, also when FCM fails. Uses the demo data (database/seed/R__demo_data.sql).
 */
@ResourceLock(IntegrationTest.SHARED_STATE)
class PushDeviceIT extends IntegrationTest {

  // Rock no Parque, cancelled; Bruno has a ticket.
  private static final UUID ROCK = UUID.fromString("30000000-0000-4000-8000-000000000005");
  private static final UUID ROCK_CANCELLED =
      UUID.fromString("50000000-0000-4000-8000-000000000003");
  private static final UUID BRUNO = UUID.fromString("10000000-0000-4000-8000-000000000012");
  private static final UUID CARLA = UUID.fromString("10000000-0000-4000-8000-000000000013");

  /** Within the minute that critical notifications have. */
  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private static final HttpClient HTTP = HttpClient.newHttpClient();

  @LocalServerPort private int port;
  @Autowired private ParticipantNotifier notifier;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectMapper json;
  @Autowired private MeterRegistry meters;

  private final String token = "it-" + UUID.randomUUID();

  @AfterEach
  void forgetBrunosDevicesAndChoices() {
    jdbc.update("DELETE FROM push_device WHERE user_id = ?", BRUNO);
    jdbc.update("DELETE FROM user_notification_setting WHERE user_id = ?", BRUNO);
  }

  @Test
  void aRegisteredPhoneGetsANewNotificationAsAPushThatOpensItsItem() throws Exception {
    double sentBefore = attempts("sent");
    HttpResponse<String> registered = register(BRUNO, token, "ANDROID");
    assertThat(registered.statusCode()).as(registered.body()).isEqualTo(200);
    UUID deviceId = UUID.fromString(json.readTree(registered.body()).get("deviceId").asString());

    assertThat(notifyBruno()).isOne();

    await(() -> !FCM.pushesTo(token).isEmpty());
    JsonNode push = FCM.pushesTo(token).get(0);
    assertThat(push.path("notification").path("title").asString()).isNotBlank();
    assertThat(push.path("data").path("type").asString()).isEqualTo("OFFICIAL_CHANGE");
    assertThat(push.path("data").path("eventId").asString()).isEqualTo(ROCK.toString());
    assertThat(push.path("data").path("causeId").asString()).isEqualTo(ROCK_CANCELLED.toString());
    await(() -> "SENT".equals(status(deviceId)));
    assertThat(attempts("sent")).isGreaterThan(sentBefore);
  }

  @Test
  void aTypeTurnedOffSendsNoPush() throws Exception {
    register(BRUNO, token, "IOS");
    jdbc.update(
        "INSERT INTO user_notification_setting (id, user_id, type, enabled)"
            + " VALUES (?, ?, 'OFFICIAL_CHANGE', false)",
        UUID.randomUUID(),
        BRUNO);

    assertThat(notifyBruno()).isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM push_delivery d JOIN push_device v ON v.id = d.device_id"
                    + " WHERE v.token = ?",
                Long.class,
                token))
        .isZero();
  }

  @Test
  void whenFcmIsDownThePushIsRetriedLaterAndTheNotificationCenterHasIt() throws Exception {
    UUID deviceId =
        UUID.fromString(
            json.readTree(register(BRUNO, token, "ANDROID").body()).get("deviceId").asString());
    FCM.answerNext(503, "{\"error\":{\"status\":\"UNAVAILABLE\"}}");
    Instant before = Instant.now();

    notifyBruno();

    await(() -> attemptsOf(deviceId) == 1 && "PENDING".equals(status(deviceId)));
    Instant next =
        jdbc.queryForObject(
            "SELECT next_attempt_at FROM push_delivery WHERE device_id = ?",
            Instant.class,
            deviceId);
    assertThat(next).isAfter(before.plusSeconds(9));
    assertThat(FCM.pushesTo(token)).isEmpty();
    HttpResponse<String> center = send(BRUNO, HttpRequest.newBuilder(url("/notifications")).GET());
    assertThat(json.readTree(center.body()).get("notifications").valueStream())
        .anyMatch(n -> n.get("causeId").asString().equals(ROCK_CANCELLED.toString()));
  }

  @Test
  void aTokenFcmNoLongerKnowsIsRemoved() throws Exception {
    register(BRUNO, token, "ANDROID");
    FCM.answerNext(
        404,
        "{\"error\":{\"status\":\"NOT_FOUND\",\"details\":[{\"errorCode\":\"UNREGISTERED\"}]}}");

    notifyBruno();

    await(() -> devicesWith(token) == 0);
  }

  @Test
  void signingOutRemovesTheDeviceAndOnlyItsParticipantMay() throws Exception {
    UUID deviceId =
        UUID.fromString(
            json.readTree(register(BRUNO, token, "IOS").body()).get("deviceId").asString());

    HttpResponse<String> byCarla = remove(CARLA, deviceId);
    assertThat(byCarla.statusCode()).isEqualTo(404);
    assertThat(json.readTree(byCarla.body()).get("code").asString()).isEqualTo("DEVICE_NOT_FOUND");
    assertThat(devicesWith(token)).isOne();

    assertThat(remove(BRUNO, deviceId).statusCode()).isEqualTo(204);
    assertThat(devicesWith(token)).isZero();
    assertThat(remove(BRUNO, deviceId).statusCode()).isEqualTo(404);
  }

  @Test
  void theSameTokenRegisteredByAnotherParticipantMovesToThem() throws Exception {
    register(BRUNO, token, "ANDROID");

    assertThat(register(CARLA, token, "ANDROID").statusCode()).isEqualTo(200);

    assertThat(
            jdbc.queryForList("SELECT user_id FROM push_device WHERE token = ?", UUID.class, token))
        .containsExactly(CARLA);
    jdbc.update("DELETE FROM push_device WHERE token = ?", token);
  }

  @Test
  void refusesABrowserOrAnInvalidToken() throws Exception {
    assertThat(register(BRUNO, token, "WEB").statusCode()).isEqualTo(400);
    assertThat(register(BRUNO, "", "ANDROID").statusCode()).isEqualTo(400);
    HttpResponse<String> spaced = register(BRUNO, "two words", "ANDROID");
    assertThat(spaced.statusCode()).isEqualTo(400);
    assertThat(json.readTree(spaced.body()).get("code").asString())
        .isEqualTo("INVALID_DEVICE_TOKEN");
    assertThat(devicesWith(token)).isZero();
  }

  @Test
  void registeringNeedsASignedInUser() throws Exception {
    HttpResponse<Void> response =
        HTTP.send(
            HttpRequest.newBuilder(url("/notifications/devices"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build(),
            HttpResponse.BodyHandlers.discarding());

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

  private String status(UUID deviceId) {
    return jdbc
        .queryForList(
            "SELECT status::text FROM push_delivery WHERE device_id = ?", String.class, deviceId)
        .stream()
        .findFirst()
        .orElse(null);
  }

  private int attemptsOf(UUID deviceId) {
    return jdbc
        .queryForList(
            "SELECT attempts FROM push_delivery WHERE device_id = ?", Integer.class, deviceId)
        .stream()
        .findFirst()
        .orElse(0);
  }

  private long devicesWith(String deviceToken) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM push_device WHERE token = ?", Long.class, deviceToken);
  }

  private double attempts(String outcome) {
    return meters.get("crowded.push.attempts").tag("outcome", outcome).counter().count();
  }

  private HttpResponse<String> register(UUID user, String deviceToken, String platform)
      throws IOException, InterruptedException {
    String body = json.writeValueAsString(Map.of("token", deviceToken, "platform", platform));
    return send(
        user,
        HttpRequest.newBuilder(url("/notifications/devices"))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body)));
  }

  private HttpResponse<String> remove(UUID user, UUID deviceId)
      throws IOException, InterruptedException {
    return send(user, HttpRequest.newBuilder(url("/notifications/devices/" + deviceId)).DELETE());
  }

  private HttpResponse<String> send(UUID user, HttpRequest.Builder request)
      throws IOException, InterruptedException {
    return HTTP.send(
        request.header("Authorization", "Bearer " + token(user, Instant.now())).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private URI url(String path) {
    return URI.create("http://localhost:" + port + path);
  }

  private static void await(BooleanSupplier condition) {
    Instant deadline = Instant.now().plus(TIMEOUT);
    while (!condition.getAsBoolean()) {
      if (Instant.now().isAfter(deadline)) {
        throw new AssertionError("Not true within " + TIMEOUT);
      }
      try {
        Thread.sleep(100);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new AssertionError("Interrupted", e);
      }
    }
  }
}
