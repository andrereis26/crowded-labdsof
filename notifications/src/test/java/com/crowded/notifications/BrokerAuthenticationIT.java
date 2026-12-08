package com.crowded.notifications;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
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
  void refusesNotificationsPublishingAMessage() throws Exception {
    // A plain channel: Spring's cached one would replace the closed channel and hide the refusal.
    CachingConnectionFactory connections = BROKER.connectAs(TestBroker.USERNAME, BROKER.password());
    try (Connection connection = connections.getRabbitConnectionFactory().newConnection()) {
      Channel channel = connection.createChannel();
      channel.confirmSelect();
      channel.basicPublish(
          "crowded.events", "notification.requested", null, "{}".getBytes(StandardCharsets.UTF_8));

      assertThatThrownBy(() -> channel.waitForConfirmsOrDie(5_000))
          .hasStackTraceContaining("ACCESS_REFUSED");
    } finally {
      connections.destroy();
    }
  }

  @Test
  void refusesNotificationsAnotherServicesQueue() {
    assertThatThrownBy(() -> rabbit.execute(channel -> channel.basicGet("core", true)))
        .hasStackTraceContaining("ACCESS_REFUSED");
  }
}
