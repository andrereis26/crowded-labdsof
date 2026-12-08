package com.crowded.notifications.notification.infrastructure.messaging;

import com.crowded.notifications.notification.application.dto.PendingPush;
import com.crowded.notifications.notification.application.dto.PushOutcome;
import com.crowded.notifications.notification.application.service.PushDispatcher;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends the pushes that are due every few seconds, well within the minute critical notifications
 * have, and counts what became of each for the operational dashboard.
 */
@Component
class PushScheduler {

  private static final Logger log = LoggerFactory.getLogger(PushScheduler.class);

  private final PushDispatcher dispatcher;
  private final int batchSize;
  private final Map<PushOutcome, Counter> outcomes = new EnumMap<>(PushOutcome.class);

  PushScheduler(
      PushDispatcher dispatcher,
      MeterRegistry meters,
      @Value("${crowded.push.batch-size}") int batchSize) {
    this.dispatcher = dispatcher;
    this.batchSize = batchSize;
    for (PushOutcome outcome : PushOutcome.values()) {
      outcomes.put(
          outcome,
          Counter.builder("crowded.push.attempts")
              .description("Push attempts, by what became of them")
              .tag("outcome", outcome.name().toLowerCase(Locale.ROOT))
              .register(meters));
    }
  }

  /** Sends one batch after another until none is due. */
  @Scheduled(fixedDelayString = "${crowded.push.poll-interval}")
  void sendDue() {
    while (sendBatch() == batchSize) {
      // A full batch: more may be due.
    }
  }

  private int sendBatch() {
    List<PendingPush> claimed = dispatcher.claimDue(batchSize);
    for (PendingPush push : claimed) {
      try {
        outcomes.get(dispatcher.deliver(push)).increment();
      } catch (RuntimeException e) {
        // Its claim times out and it is tried again; the others still go.
        log.error("Push {} failed unexpectedly", push.delivery().getId(), e);
      }
    }
    return claimed.size();
  }
}
