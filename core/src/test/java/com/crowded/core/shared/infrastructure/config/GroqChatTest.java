package com.crowded.core.shared.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Every request to the AI provider is timed by its use and outcome, for the dashboard. */
class GroqChatTest {

  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private HttpServer server;

  private String serve(int status, String body) throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext(
        "/chat/completions",
        exchange -> {
          exchange.getRequestBody().readAllBytes();
          byte[] answer = body.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(status, answer.length);
          exchange.getResponseBody().write(answer);
          exchange.close();
        });
    server.start();
    return "http://localhost:" + server.getAddress().getPort();
  }

  private GroqChat chat(String url) {
    return new GroqChat(url, "key", "model", Duration.ofSeconds(5), meters, "ticket_extraction");
  }

  @AfterEach
  void stop() {
    if (server != null) {
      server.stop(0);
    }
  }

  @Test
  void timesAnAnsweredRequestAsASuccess() throws IOException {
    String url = serve(200, "{\"choices\":[{\"message\":{\"content\":\"{}\"}}]}");

    chat(url).complete("instructions", "input", 10);

    assertThat(requests("success").count()).isEqualTo(1);
  }

  @Test
  void timesARefusedRequestAsAnError() throws IOException {
    String url = serve(500, "{}");
    GroqChat chat = chat(url);

    assertThatThrownBy(() -> chat.complete("instructions", "input", 10))
        .isInstanceOf(RuntimeException.class);

    assertThat(requests("error").count()).isEqualTo(1);
  }

  @Test
  void timesAnAnswerWithoutContentAsAnError() throws IOException {
    String url = serve(200, "{\"choices\":[]}");
    GroqChat chat = chat(url);

    assertThatThrownBy(() -> chat.complete("instructions", "input", 10))
        .isInstanceOf(IllegalStateException.class);

    assertThat(requests("error").count()).isEqualTo(1);
  }

  @Test
  void timesAnUnreachableProviderAsAnError() {
    GroqChat chat = chat("http://localhost:1");

    assertThatThrownBy(() -> chat.complete("instructions", "input", 10))
        .isInstanceOf(RuntimeException.class);

    assertThat(requests("error").count()).isEqualTo(1);
  }

  private Timer requests(String outcome) {
    return meters
        .get("crowded.ai.requests")
        .tag("use", "ticket_extraction")
        .tag("outcome", outcome)
        .timer();
  }
}
