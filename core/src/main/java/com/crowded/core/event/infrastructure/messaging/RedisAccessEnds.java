package com.crowded.core.event.infrastructure.messaging;

import com.crowded.core.event.domain.repository.AccessEnds;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * {@link AccessEnds} through Redis: after the commit, announces the participant and the event on a
 * channel that every instance subscribes to ({@link LiveEventConfiguration}).
 */
@Component
class RedisAccessEnds implements AccessEnds {

  private static final Logger log = LoggerFactory.getLogger(RedisAccessEnds.class);

  private final StringRedisTemplate redis;

  RedisAccessEnds(StringRedisTemplate redis) {
    this.redis = redis;
  }

  @Override
  public void announce(UUID userId, UUID eventId) {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              publish(userId, eventId);
            }
          });
    } else {
      publish(userId, eventId);
    }
  }

  private void publish(UUID userId, UUID eventId) {
    try {
      redis.convertAndSend(LiveEventConfiguration.ACCESS_ENDED_CHANNEL, userId + ":" + eventId);
    } catch (RuntimeException e) {
      // The stream still ends when the access token expires, and a new one is refused.
      log.warn("End of access of user {} to event {} not announced: {}", userId, eventId, e);
    }
  }
}
