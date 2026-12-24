package com.crowded.jobs.report.infrastructure.config;

import static com.crowded.jobs.report.TestReports.problem;
import static com.crowded.jobs.report.TestReports.queue;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.crowded.jobs.report.domain.exception.AiUnavailableException;
import com.crowded.jobs.report.domain.exception.InvalidAiAnswerException;
import com.crowded.jobs.report.domain.model.Report;
import com.crowded.jobs.report.domain.model.ReportGroup;
import com.crowded.jobs.report.domain.model.SimilarReports;
import com.crowded.jobs.report.domain.repository.SimilarReportFinder;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class GroqSimilarReportFinderTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(5);
  private static final String MODEL = "qwen/qwen3.8-27b";
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final Report report = problem("Sem água nas casas de banho", 0, null);
  private final ReportGroup queues = new ReportGroup(List.of(queue("Porta A", 1, null)));
  private final ReportGroup toilets =
      new ReportGroup(List.of(problem("As torneiras do WC não funcionam", 2, null)));

  private final AtomicReference<String> request = new AtomicReference<>();
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private HttpServer server;

  /** A finder on a Groq stand-in that records the request and gives a fixed answer. */
  private SimilarReportFinder answering(int status, String body) throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext(
        "/chat/completions",
        exchange -> {
          request.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          byte[] answer = body.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(status, answer.length);
          exchange.getResponseBody().write(answer);
          exchange.close();
        });
    server.start();
    return new GroupingConfiguration()
        .similarReportFinder(
            "http://localhost:" + server.getAddress().getPort(), " key ", MODEL, TIMEOUT, meters);
  }

  @AfterEach
  void stop() {
    if (server != null) {
      server.stop(0);
    }
  }

  @Test
  void sendsTheReportsAsDataAndReturnsTheIncidentTheModelNames() throws IOException {
    String content = "{\"incident\":2,\"summary\":\"Casas de banho sem água\"}";
    SimilarReportFinder finder =
        answering(
            200,
            JSON.writeValueAsString(
                Map.of("choices", List.of(Map.of("message", Map.of("content", content))))));

    assertThat(finder.find(report, List.of(queues, toilets)))
        .contains(new SimilarReports(toilets, "Casas de banho sem água"));

    JsonNode sent = JSON.readTree(request.get());
    assertThat(sent.get("model").asString()).isEqualTo(MODEL);
    assertThat(sent.get("temperature").asInt()).isZero();
    assertThat(sent.get("messages").get(0).get("content").asString())
        .isEqualTo(GroqSimilarReportFinder.INSTRUCTIONS);
    assertThat(sent.get("messages").get(1).get("content").asString())
        .isEqualTo(GroqSimilarReportFinder.input(report, List.of(queues, toilets)));
    assertThat(
            meters
                .get("crowded.ai.requests")
                .tags("use", "report_grouping", "outcome", "success")
                .timer()
                .count())
        .isOne();
  }

  @Test
  void describesEachReportWithoutIdsOrContacts() {
    Report withContacts =
        problem("Ligue 912 345 678 ou +351912345678, ana@example.com. Porta 12.", 0, null);

    assertThat(GroqSimilarReportFinder.input(withContacts, List.of(queues)))
        .isEqualTo(
            "{\"newReport\":{\"category\":\"ON_SITE_PROBLEM\",\"queue\":null,\"waitMinutes\":null,"
                + "\"crowdLevel\":null,\"description\":\"Ligue […] ou […], […] Porta 12.\"},"
                + "\"incidents\":[{\"number\":1,\"reports\":[{\"category\":\"QUEUE_LENGTH\","
                + "\"queue\":\"Porta A\",\"waitMinutes\":20,\"crowdLevel\":null,"
                + "\"description\":null}]}]}");
  }

  @Test
  void sendsAtMostThreeReportsOfAnIncidentAndTheStartOfALongDescription() {
    Report wordy = problem("á".repeat(500), 0, null);
    ReportGroup busy = new ReportGroup(List.of(wordy, wordy, wordy, wordy));

    JsonNode input = JSON.readTree(GroqSimilarReportFinder.input(wordy, List.of(busy)));

    assertThat(input.get("incidents").get(0).get("reports")).hasSize(3);
    assertThat(input.get("newReport").get("description").asString()).hasSize(200);
  }

  @Test
  void findsNothingWhenTheModelIsNotSure() {
    assertThat(
            GroqSimilarReportFinder.parse(
                "{\"incident\":null,\"summary\":null}", List.of(queues, toilets)))
        .isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Incidente 1",
        "",
        "[1]",
        "{\"incident\":1}",
        "{\"incident\":1,\"summary\":\"Fila\",\"status\":\"RESOLVED\"}",
        "{\"incident\":0,\"summary\":\"Fila\"}",
        "{\"incident\":3,\"summary\":\"Fila\"}",
        "{\"incident\":\"1\",\"summary\":\"Fila\"}",
        "{\"incident\":1,\"summary\":null}",
        "{\"incident\":1,\"summary\":\" \"}"
      })
  void refusesAnAnswerOutsideTheSchema(String answer) {
    List<ReportGroup> candidates = List.of(queues, toilets);

    assertThatThrownBy(() -> GroqSimilarReportFinder.parse(answer, candidates))
        .isInstanceOf(InvalidAiAnswerException.class);
  }

  @Test
  void isUnavailableWhenTheProviderFailsOrAnswersWithoutContent() throws IOException {
    SimilarReportFinder busy = answering(429, "{}");
    assertThatThrownBy(() -> busy.find(report, List.of(queues)))
        .isInstanceOf(AiUnavailableException.class);
    stop();
    SimilarReportFinder empty = answering(200, "{\"choices\":[]}");
    assertThatThrownBy(() -> empty.find(report, List.of(queues)))
        .isInstanceOf(AiUnavailableException.class);

    assertThat(
            meters
                .get("crowded.ai.requests")
                .tags("use", "report_grouping", "outcome", "error")
                .timer()
                .count())
        .isEqualTo(2);
  }

  @Test
  void isUnavailableWithoutAKey() {
    SimilarReportFinder none =
        new GroupingConfiguration()
            .similarReportFinder("http://localhost", " ", MODEL, TIMEOUT, meters);

    assertThatThrownBy(() -> none.find(report, List.of(queues)))
        .isInstanceOf(AiUnavailableException.class);
  }
}
