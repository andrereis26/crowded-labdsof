package com.crowded.notifications;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpAuthenticationException;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The broker refuses a caller without valid service credentials, and Notifications anything but
 * consuming its own queue (ADR 0022). Every other integration test runs as Notifications' broker
 * user, so what Notifications does is allowed.
 */
class BrokerAuthenticationIT extends IntegrationTest {

  @Autowired private RabbitTemplate rabbit;

  @Test
  void refusesAWrongPassword() {
    CachingConnectionFactory connections =
        BROKER.connectAs(TestBroker.USERNAME, "not-the-password");
    try {
      assertThatThrownBy(connections::createConnection)
          .isInstanceOf(AmqpAuthenticationException.class);
    } finally {
      connections.destroy();
    }
  }

  @Test
  void refusesNotificationsPublishingAMessage() {
    assertThatThrownBy(
            () ->
                rabbit.execute(
                    channel -> {
                      channel.confirmSelect();
                      channel.basicPublish(
                          "crowded.events",
                          "notification.requested",
                          null,
                          "{}".getBytes(StandardCharsets.UTF_8));
                      channel.waitForConfirmsOrDie(5_000);
                      return null;
                    }))
        .hasStackTraceContaining("ACCESS_REFUSED");
  }

  @Test
  void refusesNotificationsAnotherServicesQueue() {
    assertThatThrownBy(() -> rabbit.execute(channel -> channel.basicGet("core", true)))
        .hasStackTraceContaining("ACCESS_REFUSED");
  }
}
