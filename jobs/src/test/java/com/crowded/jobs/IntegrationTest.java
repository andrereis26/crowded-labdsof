package com.crowded.jobs;

import static org.junit.jupiter.api.parallel.ResourceAccessMode.READ;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/**
 * Base class of every integration test (ADR 0011). All of them share one set of containers, started
 * once per test run, and one Spring context. PostgreSQL is migrated by the crowded-database image
 * with the demo data, and the service connects as its own database user ({@link TestDatabase}):
 *
 * <ul>
 *   <li>Do not add {@code @MockitoBean}, {@code @TestPropertySource} or {@code @DirtiesContext} to
 *       a subclass: each one starts another context.
 *   <li>Tests run in parallel. A test that only reads the shared state inherits the {@link
 *       #SHARED_STATE} read lock and runs alongside the other readers.
 *   <li>A test that changes the shared state (database, broker or cache) declares
 *       {@code @ResourceLock(SHARED_STATE)}, so it runs alone. It creates its own data with unique
 *       ids and never assumes an empty table.
 * </ul>
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ResourceLock(value = IntegrationTest.SHARED_STATE, mode = READ)
public abstract class IntegrationTest {

  /** Lock on the database, the broker and the cache that every integration test shares. */
  public static final String SHARED_STATE = "shared-state";

  // Same versions as deployment/docker-compose.swarm.yml.
  private static final Network NETWORK = Network.newNetwork();
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:18-alpine")
          .withNetwork(NETWORK)
          .withNetworkAliases(TestDatabase.POSTGRES_HOST);
  static final TestBroker BROKER = new TestBroker();
  private static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:8.2-alpine").withExposedPorts(6379);
  private static final TestJwtKeys JWT_KEYS = TestJwtKeys.generate();
  private static final TestDatabase DATABASE;

  static {
    // Stopped by Testcontainers when the test JVM exits.
    Startables.deepStart(POSTGRES, BROKER.container(), REDIS).join();
    DATABASE = TestDatabase.migrate(NETWORK, POSTGRES);
  }

  /** SQL as the owner of the schema, for rows another service writes. */
  protected static JdbcTemplate asOwner() {
    return new JdbcTemplate(
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
  }

  /** The broker as its administrator, for what another service or an operator does. */
  protected static RabbitTemplate operatorRabbit() {
    return BROKER.operator();
  }

  /** Declarations as the broker's administrator, such as another service's queue. */
  protected static RabbitAdmin operatorAdmin() {
    return BROKER.operatorAdmin();
  }

  @DynamicPropertySource
  static void connectToContainers(DynamicPropertyRegistry registry) {
    registry.add("DB_URL", POSTGRES::getJdbcUrl);
    registry.add("DB_USERNAME", () -> TestDatabase.USERNAME);
    registry.add("DB_PASSWORD", DATABASE::password);
    registry.add("RABBITMQ_HOST", BROKER::host);
    registry.add("RABBITMQ_PORT", BROKER::port);
    registry.add("RABBITMQ_USERNAME", () -> TestBroker.USERNAME);
    registry.add("RABBITMQ_PASSWORD", BROKER::password);
    registry.add("METRICS_PASSWORD", () -> BROKER.passwordOf("metrics_password"));
    registry.add("REDIS_HOST", REDIS::getHost);
    registry.add("REDIS_PORT", () -> REDIS.getMappedPort(6379));
    registry.add("JWT_PUBLIC_KEY_LOCATION", JWT_KEYS::publicKeyLocation);
    registry.add(
        "crowded.weather.ipma-url", () -> "http://localhost:" + FAKE_IPMA.getAddress().getPort());
    registry.add("crowded.ai.groq.url", () -> "http://localhost:" + FAKE_AI.getAddress().getPort());
    registry.add("crowded.ai.groq.api-key", () -> "test-key");
    registry.add("spring.rabbitmq.listener.simple.retry.initial-interval", () -> "50ms");
    registry.add("spring.rabbitmq.listener.simple.retry.max-interval", () -> "200ms");
    registry.add("crowded.weather.first-retry", () -> "1ms");
    // Tests run the weather watch themselves, so it never runs in the middle of one.
    registry.add("crowded.weather.initial-delay", () -> "1d");
  }

  /** The content the stand-in for the AI answers with; null while it is down (503). */
  protected static final AtomicReference<String> AI_ANSWER = new AtomicReference<>();

  private static final HttpServer FAKE_AI = startFakeAi();

  private static HttpServer startFakeAi() {
    try {
      HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      server.createContext(
          "/chat/completions",
          exchange -> {
            exchange.getRequestBody().readAllBytes();
            String content = AI_ANSWER.get();
            if (content == null) {
              exchange.sendResponseHeaders(503, -1);
            } else {
              byte[] body =
                  JsonMapper.builder()
                      .build()
                      .writeValueAsBytes(
                          Map.of(
                              "choices", List.of(Map.of("message", Map.of("content", content)))));
              exchange.getResponseHeaders().add("Content-Type", "application/json");
              exchange.sendResponseHeaders(200, body.length);
              exchange.getResponseBody().write(body);
            }
            exchange.close();
          });
      server.start();
      return server;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** What the stand-in for IPMA answers, by path; any other path answers 503. */
  protected static final Map<String, String> IPMA_ANSWERS = new ConcurrentHashMap<>();

  private static final HttpServer FAKE_IPMA = startFakeIpma();

  private static HttpServer startFakeIpma() {
    try {
      HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      server.createContext(
          "/",
          exchange -> {
            String answer = IPMA_ANSWERS.get(exchange.getRequestURI().getPath());
            if (answer == null) {
              exchange.sendResponseHeaders(503, -1);
            } else {
              byte[] body = answer.getBytes(StandardCharsets.UTF_8);
              exchange.getResponseHeaders().add("Content-Type", "application/json");
              exchange.sendResponseHeaders(200, body.length);
              exchange.getResponseBody().write(body);
            }
            exchange.close();
          });
      server.start();
      return server;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
