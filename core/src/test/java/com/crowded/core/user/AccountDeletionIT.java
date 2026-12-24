package com.crowded.core.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.core.IntegrationTest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A participant deletes their account through the HTTP API, with data in every table that names a
 * user, whichever service writes it: their data is gone, what they reported and answered stays
 * without a link to them, and none of their sessions works.
 */
@ResourceLock(IntegrationTest.SHARED_STATE)
class AccountDeletionIT extends IntegrationTest {

  private static final HttpClient HTTP = HttpClient.newHttpClient();
  private static final String PASSWORD = "Frase-secr3ta"; // ggignore
  private static final UUID RIBEIRA = UUID.fromString("20000000-0000-4000-8000-000000000001");
  private static final UUID RIBEIRA_MEMBER =
      UUID.fromString("10000000-0000-4000-8000-000000000021");

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;

  private final JdbcTemplate owner = asOwner();

  @Test
  void deletesTheParticipantsDataAndKeepsTheirContributionsAnonymous() throws Exception {
    String email = "apagar-" + UUID.randomUUID() + "@crowded.test";
    UUID user = register(email);
    UUID other = register("fica-" + UUID.randomUUID() + "@crowded.test");
    JsonNode phone = signIn(email);
    JsonNode tablet = signIn(email);
    UUID event = event();
    connect(user, event);
    connect(other, event);
    UUID incident = incident(event);
    UUID problem = report(event, user, "ON_SITE_PROBLEM", incident, "Chão molhado.");
    UUID lost = report(event, user, "LOST_AND_FOUND", null, "Liga para o 912345678.");
    UUID othersReport = report(event, other, "ON_SITE_PROBLEM", null, "Sem luz.");
    UUID answer = confirmation(othersReport, user);
    UUID othersAnswer = confirmation(problem, other);
    UUID surveyAnswer = surveyAnswer(event, user);

    HttpResponse<String> deleted = delete(phone, PASSWORD);

    assertThat(deleted.statusCode()).isEqualTo(204);
    // Every column that refers to a user, so a table added later is checked too.
    for (String column : userColumns()) {
      String[] parts = column.split("[.]");
      assertThat(count(parts[0], parts[1], user)).as(column).isZero();
    }
    assertThat(count("app_user", "id", user)).isZero();
    assertThat(count("report_photo", "report_id", problem)).isZero();
    assertThat(count("recognition", "report_id", problem)).isZero();

    assertThat(value("SELECT description FROM report WHERE id = ?", problem))
        .isEqualTo("Chão molhado.");
    assertThat(value("SELECT coalesce(description, '-') FROM report WHERE id = ?", lost))
        .isEqualTo("-");
    assertThat(value("SELECT answer::text FROM confirmation WHERE id = ?", answer))
        .isEqualTo("YES");
    assertThat(value("SELECT answer FROM survey_response WHERE id = ?", surveyAnswer))
        .isEqualTo("Mais sombra");

    // Someone else's data is untouched.
    assertThat(count("event_connection", "user_id", other)).isEqualTo(1);
    assertThat(value("SELECT user_id::text FROM report WHERE id = ?", othersReport))
        .isEqualTo(other.toString());
    assertThat(value("SELECT user_id::text FROM confirmation WHERE id = ?", othersAnswer))
        .isEqualTo(other.toString());

    assertThat(
            jdbc.queryForList(
                "SELECT action || ' ' || details::text || ' ' || (actor_id IS NULL)"
                    + " FROM audit_log_entry WHERE entity_id = ? AND occurred_at > now() -"
                    + " interval '1 minute'",
                String.class,
                user))
        .containsExactly("ACCOUNT_DELETED {} true");

    // No session of any device works, nor does signing in again.
    for (JsonNode session : List.of(phone, tablet)) {
      assertThat(get("/me", session.get("accessToken").asString()).statusCode()).isEqualTo(401);
      assertThat(
              post("/auth/refresh", "{\"refreshToken\":\"%s\"}", text(session, "refreshToken"))
                  .statusCode())
          .isEqualTo(401);
    }
    HttpResponse<String> again =
        post("/auth/login", "{\"email\":\"%s\",\"password\":\"%s\"}", email, PASSWORD);
    assertThat(again.statusCode()).isEqualTo(401);
    assertThat(json.readTree(again.body()).get("code").asString()).isEqualTo("INVALID_CREDENTIALS");

    // The organization still works with the report, which now has nobody to notify.
    String member = token(RIBEIRA_MEMBER);
    HttpResponse<String> incidents = get("/events/" + event + "/incidents", member);
    assertThat(incidents.statusCode()).isEqualTo(200);
    assertThat(incidents.body()).contains("Chão molhado.").doesNotContain(user.toString());
    assertThat(
            send("PATCH", "/incidents/" + incident, member, "{\"status\":\"RESOLVED\"}")
                .statusCode())
        .isEqualTo(200);
    assertThat(send("POST", "/reports/" + problem + "/helpful", member, "").statusCode())
        .isEqualTo(201);

    // The email is free again, for a new and empty account.
    assertThat(register(email)).isNotEqualTo(user);
  }

  @Test
  void keepsTheAccountWhenThePasswordIsWrongOrItIsNotAParticipants() throws Exception {
    String email = "fica-" + UUID.randomUUID() + "@crowded.test";
    UUID user = register(email);
    JsonNode session = signIn(email);

    HttpResponse<String> refused = delete(session, "Outra-fr4se"); // ggignore

    assertThat(refused.statusCode()).isEqualTo(403);
    assertThat(json.readTree(refused.body()).get("code").asString()).isEqualTo("WRONG_PASSWORD");
    assertThat(count("app_user", "id", user)).isEqualTo(1);
    assertThat(get("/me", session.get("accessToken").asString()).statusCode()).isEqualTo(200);

    HttpResponse<String> member =
        send("DELETE", "/me", token(RIBEIRA_MEMBER), "{\"password\":\"crowded-demo\"}"); // ggignore
    assertThat(member.statusCode()).isEqualTo(403);
    assertThat(json.readTree(member.body()).get("code").asString()).isEqualTo("PARTICIPANTS_ONLY");
  }

  @Test
  void stopsGuessingThePasswordAfterFiveAttempts() throws Exception {
    String email = "limite-" + UUID.randomUUID() + "@crowded.test";
    register(email);
    JsonNode session = signIn(email);
    for (int attempt = 0; attempt < 5; attempt++) {
      assertThat(delete(session, "Outra-fr4se").statusCode()).isEqualTo(403); // ggignore
    }

    assertThat(delete(session, PASSWORD).statusCode()).isEqualTo(429);
  }

  /** The columns with a foreign key to {@code app_user}, as {@code table.column}. */
  private List<String> userColumns() {
    List<String> columns =
        owner.queryForList(
            "SELECT c.conrelid::regclass || '.' || a.attname FROM pg_constraint c"
                + " JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)"
                + " WHERE c.contype = 'f' AND c.confrelid = 'app_user'::regclass",
            String.class);
    assertThat(columns)
        .contains(
            "event_connection.user_id",
            "notification.user_id",
            "user_notification_setting.user_id",
            "push_device.user_id",
            "report.user_id",
            "confirmation.user_id",
            "survey_response.user_id");
    return columns;
  }

  private int count(String table, String column, UUID id) {
    Integer rows =
        owner.queryForObject(
            "SELECT count(*) FROM " + table + " WHERE " + column + " = ?", Integer.class, id);
    return rows == null ? 0 : rows;
  }

  private String value(String sql, UUID id) {
    return owner.queryForObject(sql, String.class, id);
  }

  private UUID event() {
    UUID id = UUID.randomUUID();
    String code = "A" + id.toString().replace("-", "").substring(0, 11).toUpperCase();
    owner.update(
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

  /** A connection with a ticket, a notification setting, a notification and a push device. */
  private void connect(UUID user, UUID event) {
    UUID connection = UUID.randomUUID();
    owner.update(
        "INSERT INTO event_connection (id, user_id, event_id, connected_at)"
            + " VALUES (?, ?, ?, now())",
        connection,
        user,
        event);
    owner.update(
        "INSERT INTO ticket (id, entry_code, entry_code_hash, import_method, match_method)"
            + " VALUES (?, '\\x00', ?, 'PDF_UPLOAD', 'TYPED_CODE')",
        connection,
        connection.toString());
    owner.update(
        "INSERT INTO event_notification_setting (id, event_connection_id, type, enabled)"
            + " VALUES (gen_random_uuid(), ?, 'RECOGNITION', false)",
        connection);
    owner.update(
        "INSERT INTO user_notification_setting (id, user_id, type, enabled)"
            + " VALUES (gen_random_uuid(), ?, 'RECOGNITION', false)",
        user);
    UUID notification = UUID.randomUUID();
    owner.update(
        "INSERT INTO notification (id, user_id, event_id, type, title, body, deduplication_key,"
            + " created_at) VALUES (?, ?, ?, 'RECOGNITION', 'T', 'C', ?, now())",
        notification,
        user,
        event,
        notification.toString());
    UUID device = UUID.randomUUID();
    owner.update(
        "INSERT INTO push_device (id, user_id, token, platform, registered_at)"
            + " VALUES (?, ?, ?, 'ANDROID', now())",
        device,
        user,
        device.toString());
    owner.update(
        "INSERT INTO push_delivery (id, notification_id, device_id, status, attempts)"
            + " VALUES (gen_random_uuid(), ?, ?, 'SENT', 1)",
        notification,
        device);
  }

  private UUID incident(UUID event) {
    UUID id = UUID.randomUUID();
    owner.update(
        "INSERT INTO incident (id, event_id, summary, status, grouping_method, created_at)"
            + " VALUES (?, ?, 'Chão molhado', 'OPEN', 'AI_SIMILARITY', now())",
        id,
        event);
    return id;
  }

  /** A report with a photo, marked as helpful. */
  private UUID report(UUID event, UUID reporter, String category, UUID incident, String text) {
    UUID id = UUID.randomUUID();
    owner.update(
        "INSERT INTO report (id, event_id, user_id, report_category_code, incident_id,"
            + " description, reported_at, location_verified, confidence_score,"
            + " confidence_level, confidence_computed_at)"
            + " VALUES (?, ?, ?, ?, ?, ?, now(), true, 0.0, 'LOW', now())",
        id,
        event,
        reporter,
        category,
        incident,
        text);
    owner.update(
        "INSERT INTO report_photo (report_id, media_type, content, stored_at)"
            + " VALUES (?, 'image/png', '\\x00', now())",
        id);
    owner.update(
        "INSERT INTO recognition (id, report_id, impact, granted_at)"
            + " VALUES (gen_random_uuid(), ?, 'HELPFUL', now())",
        id);
    return id;
  }

  private UUID confirmation(UUID report, UUID user) {
    UUID id = UUID.randomUUID();
    owner.update(
        "INSERT INTO confirmation_prompt (report_id, user_id, prompted_at) VALUES (?, ?, now())",
        report,
        user);
    owner.update(
        "INSERT INTO confirmation (id, report_id, user_id, answer, answered_at,"
            + " location_verified) VALUES (?, ?, ?, 'YES', now(), true)",
        id,
        report,
        user);
    return id;
  }

  private UUID surveyAnswer(UUID event, UUID user) {
    UUID survey = UUID.randomUUID();
    UUID id = UUID.randomUUID();
    owner.update(
        "INSERT INTO event_survey (id, event_id, type, text, urgent, published_at)"
            + " VALUES (?, ?, 'IDEA', 'Ideias?', false, now())",
        survey,
        event);
    owner.update(
        "INSERT INTO survey_response (id, event_survey_id, user_id, answer, responded_at)"
            + " VALUES (?, ?, ?, 'Mais sombra', now())",
        id,
        survey,
        user);
    return id;
  }

  private UUID register(String email) throws IOException, InterruptedException {
    HttpResponse<String> registered =
        post("/auth/register", "{\"email\":\"%s\",\"password\":\"%s\"}", email, PASSWORD);
    assertThat(registered.statusCode()).isEqualTo(201);
    return UUID.fromString(text(json.readTree(registered.body()), "userId"));
  }

  private JsonNode signIn(String email) throws IOException, InterruptedException {
    return json.readTree(
        post("/auth/login", "{\"email\":\"%s\",\"password\":\"%s\"}", email, PASSWORD).body());
  }

  private HttpResponse<String> delete(JsonNode session, String password)
      throws IOException, InterruptedException {
    return send(
        "DELETE", "/me", text(session, "accessToken"), "{\"password\":\"%s\"}".formatted(password));
  }

  private HttpResponse<String> post(String path, String body, Object... values)
      throws IOException, InterruptedException {
    return send("POST", path, null, body.formatted(values));
  }

  private HttpResponse<String> get(String path, String token)
      throws IOException, InterruptedException {
    return send("GET", path, token, "");
  }

  private HttpResponse<String> send(String method, String path, String token, String body)
      throws IOException, InterruptedException {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .method(method, HttpRequest.BodyPublishers.ofString(body));
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private static String text(JsonNode body, String field) {
    return body.get(field).asString();
  }
}
