package com.crowded.jobs;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpAuthenticationException;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The broker refuses a caller without valid service credentials, and Jobs anything but publishing
 * to its exchange (ADR 0022). Every other integration test runs as Jobs' broker user, so what Jobs
 * does is allowed.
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
  void refusesJobsReadingAnotherServicesQueue() {
    assertThatThrownBy(() -> rabbit.execute(channel -> channel.basicGet("core", true)))
        .hasStackTraceContaining("ACCESS_REFUSED");
  }

  @Test
  void refusesJobsAQueueOfItsOwnChoosing() {
    assertThatThrownBy(
            () ->
                rabbit.execute(
                    channel -> channel.queueDeclare("jobs-copy", false, false, true, null)))
        .hasStackTraceContaining("ACCESS_REFUSED");
  }
}
