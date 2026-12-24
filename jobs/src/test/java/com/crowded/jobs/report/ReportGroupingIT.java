package com.crowded.jobs.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.jobs.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A submitted report is compared with the event's recent ones and announced to Core with those it
 * belongs with, by a stand-in for the AI and, when that is down, by rules.
 */
@ResourceLock(IntegrationTest.SHARED_STATE)
class ReportGroupingIT extends IntegrationTest {

  private static final String EVENT = "30000000-0000-4000-8000-000000000002";
  private static final String REPORTER = "10000000-0000-4000-8000-000000000012";
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final RabbitTemplate rabbit = operatorRabbit();
  private final RabbitAdmin admin = operatorAdmin();
  private final UUID event = UUID.randomUUID();
  private Queue core;

  @BeforeEach
  void listenAsCoreAtAnEventOfItsOwn() {
    core = new Queue("grouping-it-" + UUID.randomUUID(), true, false, false);
    TopicExchange exchange = new TopicExchange("crowded.events", true, false);
    admin.declareExchange(exchange);
    admin.declareQueue(core);
    admin.declareBinding(BindingBuilder.bind(core).to(exchange).with("reports.grouped"));
    asOwner()
        .update(
            "INSERT INTO event (id, organization_id, name, description, type, status,"
                + " start_date_time, end_date_time, venue_name, address, district, latitude,"
                + " longitude, capacity, access_code) SELECT ?, organization_id, name,"
                + " description, 'PUBLIC', status, start_date_time, end_date_time, venue_name,"
                + " address, district, latitude, longitude, capacity, ? FROM event"
                + " WHERE id = ?::uuid",
            event,
            "J" + event.toString().replace("-", "").substring(0, 11).toUpperCase(),
            EVENT);
  }

  @AfterEach
  void removeWhatItAdded() {
    admin.deleteQueue(core.getName());
    AI_ANSWER.set(null);
    asOwner().update("DELETE FROM event WHERE id = ?", event);
  }

  // One test, so the AI's outage comes last: after it, the service leaves the AI alone for a while.
  @Test
  void groupsByTheAiAndByRulesOnceItIsDown() {
    UUID queue = report("QUEUE_LENGTH", "Porta A", null, null);
    submit(queue);
    assertGrouped("CATEGORY_TIME_WINDOW", null, queue);

    AI_ANSWER.set("{\"incident\":1,\"summary\":\"Fila parada na Porta A\"}");
    UUID words = report("ON_SITE_PROBLEM", null, "Ninguém entra pela porta A", null);
    submit(words);
    assertGrouped("AI_SIMILARITY", "Fila parada na Porta A", queue, words);

    AI_ANSWER.set("{\"incident\":null,\"summary\":null}");
    UUID vague = report("QUEUE_LENGTH", "Porta A", null, null);
    submit(vague);
    assertGrouped("CATEGORY_TIME_WINDOW", null, vague);

    // A lost item is never compared, and a resolved incident takes no more reports.
    UUID lost = report("LOST_AND_FOUND", null, "Uma carteira", null);
    submit(lost);
    assertGrouped("CATEGORY_TIME_WINDOW", null, lost);
    asOwner().update("DELETE FROM report WHERE event_id = ?", event);
    report("QUEUE_LENGTH", "Porta A", null, incident("RESOLVED"));
    UUID open = incident("OPEN");
    UUID grouped = report("QUEUE_LENGTH", "Porta A", null, open);

    AI_ANSWER.set(null);
    UUID fallback = report("QUEUE_LENGTH", "Porta A", null, null);
    submit(fallback);
    assertGrouped("CATEGORY_TIME_WINDOW", null, grouped, fallback);
  }

  @Test
  void deadLettersAMessageItCannotRead() {
    // A marker, since other messages may be in the dead-letter queue too.
    String body = "not json " + UUID.randomUUID();
    rabbit.send(
        "crowded.events",
        "report.submitted",
        MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
            .setContentType(MessageProperties.CONTENT_TYPE_JSON)
            .build());

    Message dead = rabbit.receive("jobs.dlq", 10_000);

    assertThat(dead).isNotNull();
    assertThat(new String(dead.getBody(), StandardCharsets.UTF_8)).isEqualTo(body);
  }

  private void submit(UUID report) {
    String body =
        "{\"messageId\":\"%s\",\"eventId\":\"%s\",\"reportId\":\"%s\"}"
            .formatted(UUID.randomUUID(), event, report);
    rabbit.send(
        "crowded.events",
        "report.submitted",
        MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
            .setContentType(MessageProperties.CONTENT_TYPE_JSON)
            .build());
  }

  private void assertGrouped(String method, String summary, UUID... reports) {
    Message message = rabbit.receive(core.getName(), 15_000);
    assertThat(message).isNotNull();
    String body = new String(message.getBody(), StandardCharsets.UTF_8);
    assertThat(body).doesNotContain(REPORTER);
    JsonNode grouped = JSON.readTree(body);
    assertThat(grouped.get("eventId").asString()).isEqualTo(event.toString());
    assertThat(grouped.get("groupingMethod").asString()).isEqualTo(method);
    JsonNode group = grouped.get("groups").get(0);
    assertThat(group.get("summary").isNull() ? null : group.get("summary").asString())
        .isEqualTo(summary);
    assertThat(group.get("reportIds").valueStream().map(id -> UUID.fromString(id.asString())))
        .containsExactly(reports);
  }

  private UUID incident(String status) {
    UUID id = UUID.randomUUID();
    asOwner()
        .update(
            "INSERT INTO incident (id, event_id, summary, status, grouping_method, created_at)"
                + " VALUES (?, ?, 'Fila', ?::incident_status, 'CATEGORY_TIME_WINDOW', now())",
            id,
            event,
            status);
    return id;
  }

  private UUID report(String category, String queuePoint, String description, UUID incident) {
    UUID id = UUID.randomUUID();
    asOwner()
        .update(
            "INSERT INTO report (id, event_id, user_id, report_category_code, incident_id,"
                + " description, reported_queue_point, reported_at, location_verified,"
                + " confidence_score, confidence_level, confidence_computed_at) VALUES"
                + " (?, ?, ?::uuid, ?, ?, ?, ?, clock_timestamp(), true, 0.5, 'MEDIUM', now())",
            id,
            event,
            REPORTER,
            category,
            incident,
            description,
            queuePoint);
    return id;
  }
}
