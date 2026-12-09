package com.crowded.notifications.notification.infrastructure.messaging;

import com.crowded.notifications.notification.application.dto.PendingPush;
import com.crowded.notifications.notification.application.dto.PushOutcome;
import com.crowded.notifications.notification.application.service.PushDispatcher;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends the pushes that are due every few seconds, well within the minute critical notifications
 * have, and counts what became of each for the operational dashboard. The pushes of a batch go out
 * side by side on virtual threads, so a large event or a slow provider does not queue them one
 * behind the other; the scheduling pool has a thread besides this job's, so the live streams'
 * heartbeat never waits for it.
 */
@Component
class PushScheduler {

  private static final Logger log = LoggerFactory.getLogger(PushScheduler.class);

  /** One run gives way after this long, so the next starts from what is due by then. */
  static final Duration LONGEST_RUN = Duration.ofSeconds(20);

  private final PushDispatcher dispatcher;
  private final Clock clock;
  private final int batchSize;
  private final Map<PushOutcome, Counter> outcomes = new EnumMap<>(PushOutcome.class);

  PushScheduler(
      PushDispatcher dispatcher,
      MeterRegistry meters,
      Clock clock,
      @Value("${crowded.push.batch-size}") int batchSize) {
    this.dispatcher = dispatcher;
    this.clock = clock;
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

  /** Sends one batch after another until none is due or the run took {@link #LONGEST_RUN}. */
  @Scheduled(fixedDelayString = "${crowded.push.poll-interval}")
  void sendDue() {
    Instant end = clock.instant().plus(LONGEST_RUN);
    while (sendBatch() == batchSize && clock.instant().isBefore(end)) {
      // A full batch: more may be due.
    }
  }

  /** Claims a batch and sends its pushes side by side, returning once each has an outcome. */
  private int sendBatch() {
    List<PendingPush> claimed = dispatcher.claimDue(batchSize);
    try (ExecutorService sends = Executors.newVirtualThreadPerTaskExecutor()) {
      for (PendingPush push : claimed) {
        sends.execute(() -> send(push));
      }
    }
    return claimed.size();
  }

  private void send(PendingPush push) {
    try {
      outcomes.get(dispatcher.deliver(push)).increment();
    } catch (RuntimeException e) {
      // Its claim times out and it is tried again; the others still go.
      log.error("Push {} failed unexpectedly", push.delivery().getId(), e);
    }
  }
}
