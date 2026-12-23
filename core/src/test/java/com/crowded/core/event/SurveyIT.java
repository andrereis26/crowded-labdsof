package com.crowded.core.event;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A member publishes surveys on the event's page through the API: only the urgent one asks
 * Notifications to notify, connected participants answer, and the member sees the results.
 */
@ResourceLock(IntegrationTest.SHARED_STATE)
class SurveyIT extends IntegrationTest {

  private static final HttpClient HTTP = HttpClient.newHttpClient();
  private static final Instant START =
      Instant.now().plus(10, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
  private static final String PASSWORD_HASH = "{bcrypt}$2a$10$" + "a".repeat(53);
  private static final String CONFIRMATION =
      """
      {"type": "CONFIRMATION", "text": "A Porta B continua fechada?",
       "options": ["Sim", "Não", "Talvez"], "urgent": true}""";
  private static final String IDEA =
      "{\"type\": \"IDEA\", \"text\": \"O que melhorarias?\", \"urgent\": false}";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  private final AmqpAdmin amqp = operatorAdmin();
  private final RabbitTemplate rabbit = operatorRabbit();
  @Autowired private JsonMapper json;

  private final UUID organization = UUID.randomUUID();
  private final UUID member = UUID.randomUUID();
  private final UUID outsider = UUID.randomUUID();
  private final UUID participant = UUID.randomUUID();
  private final UUID stranger = UUID.randomUUID();
  private final UUID event = UUID.randomUUID();
  private final String queue = "survey-it-" + UUID.randomUUID();

  @BeforeEach
  void createAnEventWithAConnectedParticipant() {
    UUID otherOrganization = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization (id, name, created_at) VALUES (?, ?, now()), (?, ?, now())",
        organization,
        "Ribeira Pedidos " + organization,
        otherOrganization,
        "Outra " + otherOrganization);
    jdbc.update(
        "INSERT INTO app_user (id, organization_id, email, password_hash, role, created_at, active, name)"
            + " VALUES (?, ?, ?, ?, 'ORGANIZATION_MEMBER', now(), true, 'Membro'),"
            + " (?, ?, ?, ?, 'ORGANIZATION_MEMBER', now(), true, 'Membro'),"
            + " (?, NULL, ?, ?, 'PARTICIPANT', now(), true, 'Ana'),"
            + " (?, NULL, ?, ?, 'PARTICIPANT', now(), true, 'Rui')",
        member,
        organization,
        member + "@crowded.test",
        PASSWORD_HASH,
        outsider,
        otherOrganization,
        outsider + "@crowded.test",
        PASSWORD_HASH,
        participant,
        participant + "@crowded.test",
        PASSWORD_HASH,
        stranger,
        stranger + "@crowded.test",
        PASSWORD_HASH);
    jdbc.update(
        "INSERT INTO event (id, organization_id, name, description, type, ticket_event_code,"
            + " start_date_time, doors_open_at, end_date_time, status, venue_name, address,"
            + " district, latitude, longitude)"
            + " VALUES (?, ?, 'Concerto', 'Teste', 'TICKETED', ?, ?, ?, ?, 'SCHEDULED',"
            + " 'Coliseu', 'Porto', 'Porto', 41.146, -8.606)",
        event,
        organization,
        "SV-" + event,
        Timestamp.from(START),
        Timestamp.from(START.minus(90, ChronoUnit.MINUTES)),
        Timestamp.from(START.plus(3, ChronoUnit.HOURS)));
    jdbc.update(
        "INSERT INTO event_connection (id, user_id, event_id, connected_at) VALUES (?, ?, ?, now())",
        UUID.randomUUID(),
        participant,
        event);
    TopicExchange exchange = new TopicExchange("crowded.events", true, false);
    amqp.declareExchange(exchange);
    Queue listener = new Queue(queue, true, false, false);
    amqp.declareQueue(listener);
    amqp.declareBinding(BindingBuilder.bind(listener).to(exchange).with("notification.requested"));
  }

  @AfterEach
  void deleteTheQueue() {
    amqp.deleteQueue(queue);
  }

  @Test
  void notifiesOnlyTheUrgentSurveyAndShowsTheAnswersToTheMemberWithoutNames() throws Exception {
    HttpResponse<String> idea = publish(member, IDEA);
    HttpResponse<String> urgent = publish(member, CONFIRMATION);

    assertThat(idea.statusCode()).isEqualTo(201);
    assertThat(urgent.statusCode()).isEqualTo(201);
    UUID ideaId = id(idea);
    UUID urgentId = id(urgent);
    assertThat(
            jdbc.queryForList(
                "SELECT label FROM survey_option WHERE event_survey_id = ? ORDER BY position",
                String.class,
                urgentId))
        .containsExactly("Sim", "Não", "Talvez");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM audit_log_entry WHERE entity_id = ? AND actor_id = ?"
                    + " AND action = 'SURVEY_PUBLISHED'",
                Integer.class,
                urgentId,
                member))
        .isOne();

    List<String> before = new ArrayList<>();
    Message message = receiveFor(urgentId, before, 10_000);
    assertThat(message).isNotNull();
    JsonNode request = json.readTree(message.getBody());
    assertThat(request.get("type").asString()).isEqualTo("ORGANIZATION_SURVEY");
    assertThat(request.get("eventId").asString()).isEqualTo(event.toString());
    // The relay publishes in order, so a request for the idea would have come first.
    assertThat(before).doesNotContain(ideaId.toString());

    JsonNode seen = json.readTree(list(participant).body());
    assertThat(seen.size()).isEqualTo(2);
    assertThat(seen.get(0).get("id").asString()).isEqualTo(urgentId.toString());
    assertThat(seen.get(0).get("myAnswer").isNull()).isTrue();
    assertThat(seen.get(0).get("results").isNull()).isTrue();

    assertThat(answer(participant, urgentId, "Sim").statusCode()).isEqualTo(200);
    assertThat(answer(participant, urgentId, " Não ").statusCode()).isEqualTo(200);
    assertThat(answer(participant, ideaId, "Mais água").statusCode()).isEqualTo(200);

    assertThat(json.readTree(list(participant).body()).get(0).get("myAnswer").asString())
        .isEqualTo("Não");
    JsonNode results = json.readTree(list(member).body());
    assertThat(results.get(0).get("myAnswer").isNull()).isTrue();
    assertThat(results.get(0).get("results").get("responses").asInt()).isOne();
    assertThat(results.get(0).get("results").get("counts").toString()).isEqualTo("[0,1,0]");
    assertThat(results.get(1).get("results").get("ideas").toString()).isEqualTo("[\"Mais água\"]");
    assertThat(results.toString()).doesNotContain(participant.toString());
  }

  @Test
  void refusesStrangersOtherOrganizationsInvalidSurveysAndAnswersAndClosedSurveys()
      throws Exception {
    UUID survey = id(publish(member, CONFIRMATION));

    assertThat(code(list(stranger))).isEqualTo("NOT_CONNECTED");
    assertThat(code(answer(stranger, survey, "Sim"))).isEqualTo("NOT_CONNECTED");
    assertThat(code(answer(member, survey, "Sim"))).isEqualTo("NOT_CONNECTED");
    assertThat(code(publish(outsider, IDEA))).isEqualTo("NOT_EVENT_ORGANIZATION");
    assertThat(
            code(
                publish(
                    member,
                    "{\"type\": \"CHOICE\", \"text\": \"Onde?\", \"options\": [\"Aqui\"],"
                        + " \"urgent\": false}")))
        .isEqualTo("SURVEY_OPTIONS_REQUIRED");
    assertThat(code(answer(participant, survey, "Nunca"))).isEqualTo("SURVEY_ANSWER_INVALID");
    assertThat(code(answer(participant, UUID.randomUUID(), "Sim"))).isEqualTo("SURVEY_NOT_FOUND");

    jdbc.update(
        "UPDATE event_survey SET closes_at = now() - interval '1 minute' WHERE id = ?", survey);
    HttpResponse<String> closed = answer(participant, survey, "Sim");
    assertThat(closed.statusCode()).isEqualTo(409);
    assertThat(code(closed)).isEqualTo("SURVEY_CLOSED");
    assertThat(json.readTree(list(participant).body()).get(0).get("open").asBoolean()).isFalse();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM survey_response WHERE event_survey_id = ?",
                Integer.class,
                survey))
        .isZero();
  }

  /**
   * The next message about {@code survey}, or null; the cause ids of the messages before it go to
   * {@code before}. Messages of the other tests are skipped: the relay can publish one after its
   * test ended.
   */
  private Message receiveFor(UUID survey, List<String> before, long timeoutMillis) {
    long deadline = System.currentTimeMillis() + timeoutMillis;
    for (long left = timeoutMillis; left > 0; left = deadline - System.currentTimeMillis()) {
      Message message = rabbit.receive(queue, left);
      if (message != null) {
        String cause = json.readTree(message.getBody()).get("causeId").asString();
        if (cause.equals(survey.toString())) {
          return message;
        }
        before.add(cause);
      }
    }
    return null;
  }

  private UUID id(HttpResponse<String> response) {
    return UUID.fromString(json.readTree(response.body()).get("id").asString());
  }

  private String code(HttpResponse<String> response) {
    return json.readTree(response.body()).get("code").asString();
  }

  private HttpResponse<String> publish(UUID user, String body)
      throws IOException, InterruptedException {
    return send(
        user,
        "/events/" + event + "/surveys",
        HttpRequest.newBuilder().POST(HttpRequest.BodyPublishers.ofString(body)));
  }

  private HttpResponse<String> answer(UUID user, UUID survey, String answer)
      throws IOException, InterruptedException {
    return send(
        user,
        "/surveys/" + survey + "/response",
        HttpRequest.newBuilder()
            .PUT(HttpRequest.BodyPublishers.ofString("{\"answer\": \"" + answer + "\"}")));
  }

  private HttpResponse<String> list(UUID user) throws IOException, InterruptedException {
    return send(user, "/events/" + event + "/surveys", HttpRequest.newBuilder().GET());
  }

  private HttpResponse<String> send(UUID user, String path, HttpRequest.Builder request)
      throws IOException, InterruptedException {
    return HTTP.send(
        request
            .uri(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + token(user))
            .header("Content-Type", "application/json")
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }
}
