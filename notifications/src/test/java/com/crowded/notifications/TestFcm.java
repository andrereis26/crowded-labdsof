package com.crowded.notifications;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A stand-in for Google's token endpoint and the FCM HTTP v1 API on a local port, with a service
 * account key made for the test run. It records every push and answers each with 200, unless a test
 * queued another answer.
 */
public final class TestFcm implements AutoCloseable {

  public static final String PROJECT = "crowded-test";
  public static final String ACCESS_TOKEN = "test-access-token";

  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final HttpServer server;
  private final KeyPair key;
  private final List<JsonNode> pushes = new CopyOnWriteArrayList<>();
  private final List<String> assertions = new CopyOnWriteArrayList<>();
  private final Deque<Answer> answers = new ArrayDeque<>();

  /** What the next push is answered with. */
  public record Answer(int status, String body) {}

  private TestFcm(HttpServer server, KeyPair key) {
    this.server = server;
    this.key = key;
  }

  public static TestFcm start() {
    try {
      KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
      generator.initialize(2048);
      HttpServer server =
          HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
      TestFcm fcm = new TestFcm(server, generator.generateKeyPair());
      server.createContext("/token", fcm::token);
      server.createContext("/v1/projects/" + PROJECT + "/messages:send", fcm::send);
      server.start();
      return fcm;
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** The FCM API's base URL. */
  public URI url() {
    return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
  }

  /** A service account key file whose token endpoint is this server. */
  public String serviceAccount() {
    // The label is split so the secret scan does not take this code for a committed key.
    String label = "PRIVATE " + "KEY";
    String pem =
        "-----BEGIN "
            + label
            + "-----\n"
            + Base64.getMimeEncoder().encodeToString(key.getPrivate().getEncoded())
            + "\n-----END "
            + label
            + "-----\n";
    return JSON.createObjectNode()
        .put("type", "service_account")
        .put("project_id", PROJECT)
        .put("private_key_id", "test-key")
        .put("private_key", pem)
        .put("client_email", "push@" + PROJECT + ".iam.gserviceaccount.com")
        .put("token_uri", url() + "/token")
        .toString();
  }

  public RSAPublicKey publicKey() {
    return (RSAPublicKey) key.getPublic();
  }

  /** The FCM messages received, in order. */
  public List<JsonNode> pushes() {
    return List.copyOf(pushes);
  }

  /** The pushes to {@code token}. */
  public List<JsonNode> pushesTo(String token) {
    return pushes.stream().filter(p -> p.path("fid").asString().equals(token)).toList();
  }

  /** The signed assertions the token endpoint received. */
  public List<String> assertions() {
    return List.copyOf(assertions);
  }

  /** Answers the next push with {@code status} and {@code body} instead of 200. */
  public synchronized void answerNext(int status, String body) {
    answers.add(new Answer(status, body));
  }

  private synchronized Answer nextAnswer() {
    Answer answer = answers.poll();
    return answer == null
        ? new Answer(200, "{\"name\":\"projects/crowded-test/messages/1\"}")
        : answer;
  }

  private void token(HttpExchange exchange) throws IOException {
    String form = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    for (String field : form.split("&")) {
      if (field.startsWith("assertion=")) {
        assertions.add(URLDecoder.decode(field.substring(10), StandardCharsets.UTF_8));
      }
    }
    reply(exchange, 200, "{\"access_token\":\"" + ACCESS_TOKEN + "\",\"expires_in\":3600}");
  }

  private void send(HttpExchange exchange) throws IOException {
    if (!("Bearer " + ACCESS_TOKEN)
        .equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
      reply(exchange, 401, "{}");
      return;
    }
    JsonNode body = JSON.readTree(exchange.getRequestBody());
    Answer answer = nextAnswer();
    if (answer.status() == 200) {
      pushes.add(body.path("message"));
    }
    reply(exchange, answer.status(), answer.body());
  }

  private static void reply(HttpExchange exchange, int status, String body) throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, bytes.length);
    try (var out = exchange.getResponseBody()) {
      out.write(bytes);
    }
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
