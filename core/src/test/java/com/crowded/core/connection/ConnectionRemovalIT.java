package com.crowded.core.connection;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.core.IntegrationTest;
import com.crowded.core.connection.domain.repository.ConnectionRepository;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * A participant leaves a public event: the connection is deleted, the event page and the live
 * stream are refused, an open stream ends at once, and it stays open while another connection still
 * gives access.
 */
@ResourceLock(IntegrationTest.SHARED_STATE)
class ConnectionRemovalIT extends IntegrationTest {

  private static final HttpClient HTTP = HttpClient.newHttpClient();
  private static final Instant START =
      Instant.now().plus(20, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
  private static final String PASSWORD_HASH = "{bcrypt}$2a$10$" + "a".repeat(53);

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;
  @Autowired private ConnectionRepository connections;

  private final UUID organization = UUID.randomUUID();
  private final UUID ana = UUID.randomUUID();
  private final UUID bruno = UUID.randomUUID();
  private final String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();

  private UUID event;
  private UUID connection;

  @BeforeEach
  void joinAPublicEvent() throws Exception {
    jdbc.update(
        "INSERT INTO organization (id, name, created_at) VALUES (?, ?, now())",
        organization,
        "Arraiais " + organization);
    insertParticipant(ana);
    insertParticipant(bruno);
    event = insertPublicEvent("LEAVE-" + suffix);
    HttpResponse<String> joined =
        send(
            ana,
            "POST",
            "/connections",
            json.writeValueAsString(java.util.Map.of("accessCode", "LEAVE-" + suffix)));
    connection = UUID.fromString(json.readTree(joined.body()).get("connectionId").asString());
  }

  @Test
  void leavesTheEventAndLosesItsPageHistoryAndLiveStream() throws Exception {
    assertThat(send(ana, "GET", "/events/" + event, null).statusCode()).isEqualTo(200);

    HttpResponse<String> left = send(ana, "DELETE", "/me/connections/" + connection, null);

    assertThat(left.statusCode()).isEqualTo(204);
    assertThat(connections.isConnected(ana, event)).isFalse();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM event_connection WHERE id = ?", Integer.class, connection))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM access_code_connection WHERE id = ?",
                Integer.class,
                connection))
        .isZero();
    for (String path : new String[] {"", "/changes", "/live"}) {
      HttpResponse<String> refused = send(ana, "GET", "/events/" + event + path, null);
      assertThat(refused.statusCode()).isEqualTo(403);
      assertThat(json.readTree(refused.body()).get("code").asString()).isEqualTo("NOT_CONNECTED");
    }
  }

  @Test
  void endsTheOpenLiveStreamAtOnce() throws Exception {
    HttpResponse<InputStream> stream = openStream(ana);
    assertThat(stream.statusCode()).isEqualTo(200);
    CompletableFuture<Void> ended = endOf(stream);
    assertThat(ended).isNotDone();

    send(ana, "DELETE", "/me/connections/" + connection, null);

    ended.get(10, TimeUnit.SECONDS);
  }

  @Test
  void keepsTheStreamsOfOtherParticipants() throws Exception {
    send(bruno, "POST", "/connections", joinBody());
    HttpResponse<InputStream> brunosStream = openStream(bruno);
    CompletableFuture<Void> brunoEnded = endOf(brunosStream);
    CompletableFuture<Void> anaEnded = endOf(openStream(ana));

    send(ana, "DELETE", "/me/connections/" + connection, null);

    // Ana's stream ends on the same announcement that would end Bruno's.
    anaEnded.get(10, TimeUnit.SECONDS);
    assertThat(brunoEnded).isNotDone();
    assertThat(send(bruno, "GET", "/events/" + event, null).statusCode()).isEqualTo(200);
    brunosStream.body().close();
  }

  @Test
  void keepsAccessAndTheStreamWhileAnotherConnectionToTheEventRemains() throws Exception {
    jdbc.update(
        "INSERT INTO event_connection (id, user_id, event_id, connected_at)"
            + " VALUES (?, ?, ?, now())",
        UUID.randomUUID(),
        ana,
        event);
    HttpResponse<InputStream> stream = openStream(ana);
    CompletableFuture<Void> ended = endOf(stream);

    HttpResponse<String> left = send(ana, "DELETE", "/me/connections/" + connection, null);

    assertThat(left.statusCode()).isEqualTo(204);
    // Bruno leaves after Ana: once his stream ends, an announcement for Ana would have come too.
    HttpResponse<String> brunoJoined = send(bruno, "POST", "/connections", joinBody());
    CompletableFuture<Void> brunoEnded = endOf(openStream(bruno));
    send(
        bruno,
        "DELETE",
        "/me/connections/" + json.readTree(brunoJoined.body()).get("connectionId").asString(),
        null);
    brunoEnded.get(10, TimeUnit.SECONDS);
    assertThat(ended).isNotDone();
    assertThat(connections.isConnected(ana, event)).isTrue();
    assertThat(send(ana, "GET", "/events/" + event, null).statusCode()).isEqualTo(200);
    stream.body().close();
  }

  @Test
  void refusesAnotherParticipantsConnectionAnUnknownOneAndALeftOne() throws Exception {
    for (UUID user : new UUID[] {bruno, ana}) {
      UUID id = user.equals(bruno) ? connection : UUID.randomUUID();
      HttpResponse<String> refused = send(user, "DELETE", "/me/connections/" + id, null);
      assertThat(refused.statusCode()).isEqualTo(404);
      assertThat(json.readTree(refused.body()).get("code").asString())
          .isEqualTo("CONNECTION_NOT_FOUND");
    }
    assertThat(connections.isConnected(ana, event)).isTrue();

    send(ana, "DELETE", "/me/connections/" + connection, null);
    assertThat(send(ana, "DELETE", "/me/connections/" + connection, null).statusCode())
        .isEqualTo(404);
  }

  @Test
  void letsTheParticipantJoinAgainWithTheAccessCode() throws Exception {
    send(ana, "DELETE", "/me/connections/" + connection, null);

    HttpResponse<String> again = send(ana, "POST", "/connections", joinBody());

    assertThat(again.statusCode()).isEqualTo(201);
    assertThat(send(ana, "GET", "/events/" + event, null).statusCode()).isEqualTo(200);
  }

  @Test
  void refusesARemovalWithoutASession() throws Exception {
    HttpResponse<String> response =
        HTTP.send(
            HttpRequest.newBuilder(
                    URI.create("http://localhost:" + port + "/me/connections/" + connection))
                .DELETE()
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(connections.isConnected(ana, event)).isTrue();
  }

  private String joinBody() {
    return json.writeValueAsString(java.util.Map.of("accessCode", "LEAVE-" + suffix));
  }

  private HttpResponse<InputStream> openStream(UUID user) throws Exception {
    return HTTP.send(
        HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/events/" + event + "/live"))
            .timeout(Duration.ofSeconds(20))
            .header("Authorization", "Bearer " + token(user))
            .build(),
        HttpResponse.BodyHandlers.ofInputStream());
  }

  /** Completes when the server ends the stream. */
  private static CompletableFuture<Void> endOf(HttpResponse<InputStream> stream) {
    return CompletableFuture.runAsync(
        () -> {
          try (InputStream body = stream.body()) {
            while (body.read() != -1) {
              // Reads until the server closes the stream.
            }
          } catch (IOException e) {
            // A closed stream also ends the read.
          }
        });
  }

  private HttpResponse<String> send(UUID user, String method, String path, String body)
      throws IOException, InterruptedException {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + token(user));
    if (body == null) {
      request.method(method, HttpRequest.BodyPublishers.noBody());
    } else {
      request
          .header("Content-Type", "application/json")
          .method(method, HttpRequest.BodyPublishers.ofString(body));
    }
    return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private UUID insertPublicEvent(String code) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO event (id, organization_id, name, description, type, access_code,"
            + " start_date_time, end_date_time, status, venue_name, address, district, latitude,"
            + " longitude) VALUES (?, ?, 'Arraial', 'Teste', 'PUBLIC'::event_type, ?, ?, ?,"
            + " 'SCHEDULED'::event_status, 'Fontainhas', 'Porto', 'Porto', 41.14, -8.6)",
        id,
        organization,
        code,
        Timestamp.from(START),
        Timestamp.from(START.plus(3, ChronoUnit.HOURS)));
    return id;
  }

  private void insertParticipant(UUID id) {
    jdbc.update(
        "INSERT INTO app_user (id, organization_id, email, password_hash, role, created_at,"
            + " active, name) VALUES (?, NULL, ?, ?, 'PARTICIPANT'::role, now(), true, 'Pessoa')",
        id,
        id + "@crowded.test",
        PASSWORD_HASH);
  }
}
