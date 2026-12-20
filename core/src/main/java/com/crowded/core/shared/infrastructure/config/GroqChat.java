package com.crowded.core.shared.infrastructure.config;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * One chat request to a model on Groq's OpenAI-compatible API (ADR 0020, ADR 0025), at temperature
 * 0 and answered as one JSON object. The callers check the answer against their own schema. Each
 * request is timed by its use and outcome, for the AI latency and error rate on the dashboard.
 */
public final class GroqChat {

  private final RestClient client;
  private final String model;
  private final Timer succeeded;
  private final Timer failed;

  /**
   * @param use what the requests are for, such as {@code alert_draft}, to tell them apart on the
   *     dashboard
   */
  public GroqChat(
      String baseUrl,
      String apiKey,
      String model,
      Duration timeout,
      MeterRegistry meters,
      String use) {
    HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
    requests.setReadTimeout(timeout);
    this.client =
        RestClient.builder()
            .baseUrl(baseUrl)
            .requestFactory(requests)
            .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
            .build();
    this.model = model;
    this.succeeded = requests(meters, use, "success");
    this.failed = requests(meters, use, "error");
  }

  private static Timer requests(MeterRegistry meters, String use, String outcome) {
    return Timer.builder("crowded.ai.requests")
        .description("Requests to the AI provider, from sending until the answer was read")
        .tag("use", use)
        .tag("outcome", outcome)
        .publishPercentileHistogram()
        .register(meters);
  }

  /**
   * The model's raw answer to {@code input} under the system {@code instructions}.
   *
   * @param maxAnswerTokens caps the answer, so a manipulated input cannot make it long and costly
   * @throws IllegalStateException when the provider answers without content
   * @throws org.springframework.web.client.RestClientException when the request fails
   */
  public String complete(String instructions, String input, int maxAnswerTokens) {
    Timer.Sample sample = Timer.start();
    try {
      String content = request(instructions, input, maxAnswerTokens);
      sample.stop(succeeded);
      return content;
    } catch (RuntimeException e) {
      sample.stop(failed);
      throw e;
    }
  }

  private String request(String instructions, String input, int maxAnswerTokens) {
    Map<String, Object> request =
        Map.of(
            "model",
            model,
            "temperature",
            0,
            "max_completion_tokens",
            maxAnswerTokens,
            "response_format",
            Map.of("type", "json_object"),
            "messages",
            List.of(
                Map.of("role", "system", "content", instructions),
                Map.of("role", "user", "content", input)));
    JsonNode answer =
        client
            .post()
            .uri("/chat/completions")
            .contentType(MediaType.APPLICATION_JSON)
            .body(request)
            .retrieve()
            .body(JsonNode.class);
    JsonNode message = answer == null ? null : answer.path("choices").path(0).path("message");
    if (message == null || !message.path("content").isString()) {
      throw new IllegalStateException("The AI provider answered without content");
    }
    return message.path("content").asString();
  }
}
