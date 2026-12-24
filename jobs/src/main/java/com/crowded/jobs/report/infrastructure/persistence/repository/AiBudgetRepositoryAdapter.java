package com.crowded.jobs.report.infrastructure.persistence.repository;

import com.crowded.jobs.report.domain.repository.AiBudget;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * One counter per event and hour in Redis (ADR 0004), created by its first request with its expiry.
 * When Redis is down nothing is sent to the AI, rather than without a limit.
 */
@Component
class AiBudgetRepositoryAdapter implements AiBudget {

  private static final Logger log = LoggerFactory.getLogger(AiBudgetRepositoryAdapter.class);

  private static final String PREFIX = "rate-limit:report-grouping:";
  private static final Duration WINDOW = Duration.ofHours(1);

  private final StringRedisTemplate redis;
  private final int limit;

  AiBudgetRepositoryAdapter(
      StringRedisTemplate redis, @Value("${crowded.grouping.ai-requests-per-event:60}") int limit) {
    this.redis = redis;
    this.limit = limit;
  }

  @Override
  public boolean tryTake(UUID eventId) {
    String counter = PREFIX + eventId;
    try {
      Long taken = redis.opsForValue().increment(counter);
      // The first request starts the hour. A counter left without expiry, if setting it failed
      // once, would block for good: it gets one when it is over the limit.
      if (taken != null
          && (taken == 1 || taken > limit && Long.valueOf(-1).equals(redis.getExpire(counter)))) {
        redis.expire(counter, WINDOW);
      }
      return taken != null && taken <= limit;
    } catch (DataAccessException e) {
      log.warn("The AI requests of event {} cannot be counted: using the rules", eventId, e);
      return false;
    }
  }
}
