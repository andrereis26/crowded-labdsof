package com.crowded.core.report.infrastructure.messaging;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Core's queue for grouped reports and its dead-letter queue. It is apart from the weather's, so
 * one kind of message that keeps failing never holds back the other; retries are the same for both.
 */
@Configuration(proxyBeanMethods = false)
class GroupingMessagingConfiguration {

  /** Queue of Jobs' {@code ReportsGrouped}. */
  static final String QUEUE = "core.reports";

  /** Where messages that keep failing wait for inspection and replay. */
  static final String DEAD_LETTER_QUEUE = QUEUE + ".dlq";

  /** Routing key of Jobs' {@code ReportsGrouped}. */
  static final String REPORTS_GROUPED = "reports.grouped";

  @Bean
  Queue groupedReportsQueue() {
    // Rejected messages go through the default exchange to the dead-letter queue.
    return QueueBuilder.durable(QUEUE)
        .deadLetterExchange("")
        .deadLetterRoutingKey(DEAD_LETTER_QUEUE)
        .build();
  }

  @Bean
  Queue groupedReportsDeadLetterQueue() {
    return QueueBuilder.durable(DEAD_LETTER_QUEUE).build();
  }

  @Bean
  Binding reportsGroupedBinding(Queue groupedReportsQueue, TopicExchange crowdedEvents) {
    return BindingBuilder.bind(groupedReportsQueue).to(crowdedEvents).with(REPORTS_GROUPED);
  }
}
