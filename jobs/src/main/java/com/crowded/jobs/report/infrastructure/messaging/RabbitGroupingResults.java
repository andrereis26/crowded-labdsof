package com.crowded.jobs.report.infrastructure.messaging;

import com.crowded.jobs.report.domain.model.ReportsGrouped;
import com.crowded.jobs.report.domain.repository.GroupingResults;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes {@link ReportsGrouped} as JSON and waits for the broker to confirm it. It needs no
 * outbox: until then the message about the report is not acknowledged, so it is delivered again.
 */
@Component
class RabbitGroupingResults implements GroupingResults {

  private static final Duration CONFIRM_TIMEOUT = Duration.ofSeconds(5);

  private final RabbitTemplate rabbit;
  private final JsonMapper json;
  private final TopicExchange crowdedEvents;

  RabbitGroupingResults(RabbitTemplate rabbit, JsonMapper json, TopicExchange crowdedEvents) {
    this.rabbit = rabbit;
    this.json = json;
    this.crowdedEvents = crowdedEvents;
  }

  @Override
  public void publish(ReportsGrouped message) {
    MessageProperties properties = new MessageProperties();
    properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
    properties.setMessageId(message.messageId().toString());
    properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
    Message amqp =
        MessageBuilder.withBody(json.writeValueAsString(message).getBytes(StandardCharsets.UTF_8))
            .andProperties(properties)
            .build();
    rabbit.invoke(
        operations -> {
          operations.send(crowdedEvents.getName(), ReportsGrouped.ROUTING_KEY, amqp);
          operations.waitForConfirmsOrDie(CONFIRM_TIMEOUT.toMillis());
          return null;
        });
  }
}
