package com.crowded.core;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpAuthenticationException;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The broker refuses a caller without valid service credentials, and Core outside its own exchange
 * and queues (ADR 0022). Every other integration test runs as Core's broker user, so what Core does
 * is allowed.
 */
class BrokerAuthenticationIT extends IntegrationTest {

  @Autowired private RabbitTemplate rabbit;

  @Test
  void refusesAWrongPassword() {
    assertRefusedSignIn(TestBroker.USERNAME, "not-the-password");
  }

  @Test
  void refusesTheImageDefaultUser() {
    assertRefusedSignIn("guest", "guest");
  }

  @Test
  void refusesTheMetricsUserOnTheBroker() {
    CachingConnectionFactory connections =
        BROKER.connectAs("prometheus", BROKER.passwordOf("metrics_password"));
    try {
      assertThatThrownBy(() -> new RabbitTemplate(connections).execute(channel -> channel))
          .hasStackTraceContaining("access to vhost '/' refused");
    } finally {
      connections.destroy();
    }
  }

  @Test
  void refusesCoreAnotherServicesQueue() {
    assertThatThrownBy(() -> rabbit.execute(channel -> channel.basicGet("notifications", true)))
        .hasStackTraceContaining("ACCESS_REFUSED");
  }

  @Test
  void refusesCoreAQueueOfItsOwnChoosing() {
    assertThatThrownBy(
            () ->
                rabbit.execute(
                    channel -> channel.queueDeclare("core-copy", false, false, true, null)))
        .hasStackTraceContaining("ACCESS_REFUSED");
  }

  private static void assertRefusedSignIn(String username, String password) {
    CachingConnectionFactory connections = BROKER.connectAs(username, password);
    try {
      assertThatThrownBy(connections::createConnection)
          .isInstanceOf(AmqpAuthenticationException.class);
    } finally {
      connections.destroy();
    }
  }
}
