package com.crowded.notifications;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.MountableFile;

/**
 * RabbitMQ started the way a deployment starts it (ADR 0022): {@code
 * ../deployment/rabbitmq/start.sh} creates one user per service. The service connects as its own
 * user, so a test fails on an exchange or queue this service may not use. What a test does in the
 * place of another service, or of an operator, goes through {@link #operator()}.
 */
final class TestBroker {

  /** This service's broker user. */
  static final String USERNAME = "crowded_notifications";

  /** The broker's administrator. */
  static final String ADMIN = "crowded";

  private static final int AMQP_PORT = 5672;
  private static final String START = "/usr/local/bin/crowded-rabbitmq-start.sh";
  private static final SecureRandom RANDOM = new SecureRandom();

  // Secret file -> password, as Swarm mounts them in /run/secrets.
  private final Map<String, String> passwords =
      Map.of(
          "rabbitmq_password", randomPassword(),
          "core_rabbitmq_password", randomPassword(),
          "jobs_rabbitmq_password", randomPassword(),
          "notifications_rabbitmq_password", randomPassword(),
          "metrics_password", randomPassword());
  private final GenericContainer<?> container;
  private CachingConnectionFactory operatorConnections;

  TestBroker() {
    GenericContainer<?> rabbitmq =
        new GenericContainer<>("rabbitmq:4.4-alpine")
            .withCopyFileToContainer(
                MountableFile.forHostPath(Path.of("..", "deployment", "rabbitmq", "start.sh")),
                START)
            .withEnv("RABBITMQ_USERNAME", ADMIN)
            .withCreateContainerCmdModifier(command -> command.withEntrypoint("sh", START))
            .withExposedPorts(AMQP_PORT)
            .waitingFor(Wait.forLogMessage(".*Server startup complete.*", 1));
    passwords.forEach(
        (file, password) ->
            rabbitmq.withCopyToContainer(Transferable.of(password), "/run/secrets/" + file));
    container = rabbitmq;
  }

  GenericContainer<?> container() {
    return container;
  }

  String host() {
    return container.getHost();
  }

  int port() {
    return container.getMappedPort(AMQP_PORT);
  }

  /** Password of {@link #USERNAME}. */
  String password() {
    return passwords.get("notifications_rabbitmq_password");
  }

  /** Password of another service's user, by its secret file's name. */
  String passwordOf(String secretFile) {
    return passwords.get(secretFile);
  }

  /** Connections to the broker as {@code username}; the caller destroys the factory. */
  CachingConnectionFactory connectAs(String username, String password) {
    CachingConnectionFactory connections = new CachingConnectionFactory(host(), port());
    connections.setUsername(username);
    connections.setPassword(password);
    return connections;
  }

  /** A template as the administrator, for what other services or operators do. */
  synchronized RabbitTemplate operator() {
    if (operatorConnections == null) {
      operatorConnections = connectAs(ADMIN, passwords.get("rabbitmq_password"));
    }
    return new RabbitTemplate(operatorConnections);
  }

  /** Declarations as the administrator, such as another service's queue. */
  RabbitAdmin operatorAdmin() {
    return new RabbitAdmin(operator());
  }

  private static String randomPassword() {
    byte[] bytes = new byte[16];
    RANDOM.nextBytes(bytes);
    return HexFormat.of().formatHex(bytes);
  }
}
