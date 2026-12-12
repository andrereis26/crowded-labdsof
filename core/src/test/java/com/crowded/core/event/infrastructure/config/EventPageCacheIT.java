package com.crowded.core.event.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.core.IntegrationTest;
import com.crowded.core.event.application.service.EventPages;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The page cache writes to Redis before the call returns, so a page dropped before a change is
 * announced is already gone for whoever reads it on the announcement.
 */
@ResourceLock(IntegrationTest.SHARED_STATE)
class EventPageCacheIT extends IntegrationTest {

  @Autowired private JdbcTemplate jdbc;
  @Autowired private EventPages pages;
  @Autowired private CacheManager caches;
  @Autowired private StringRedisTemplate redis;

  @Test
  void storesAndDropsAPageBeforeTheCallReturns() {
    UUID event = insertEvent();
    String key = "core:" + EventPages.CACHE + "::" + event;
    Cache cache = caches.getCache(EventPages.CACHE);

    // Repeated, because a write left in the background is only sometimes late.
    for (int round = 0; round < 50; round++) {
      pages.current(event);
      assertThat(redis.hasKey(key)).as("stored in round %d", round).isTrue();

      cache.evict(event);
      assertThat(redis.hasKey(key)).as("dropped in round %d", round).isFalse();
    }
  }

  private UUID insertEvent() {
    UUID organization = UUID.randomUUID();
    UUID event = UUID.randomUUID();
    Instant start = Instant.now().plus(30, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
    jdbc.update(
        "INSERT INTO organization (id, name, created_at) VALUES (?, ?, now())",
        organization,
        "Cache " + organization);
    jdbc.update(
        "INSERT INTO event (id, organization_id, name, description, type, ticket_event_code,"
            + " start_date_time, doors_open_at, end_date_time, status, venue_name, address,"
            + " district, latitude, longitude)"
            + " VALUES (?, ?, 'Concerto', 'Teste', 'TICKETED', ?, ?, ?, ?, 'SCHEDULED',"
            + " 'Coliseu', 'Porto', 'Porto', 41.146, -8.606)",
        event,
        organization,
        "CACHE-" + event,
        Timestamp.from(start),
        Timestamp.from(start.minus(90, ChronoUnit.MINUTES)),
        Timestamp.from(start.plus(3, ChronoUnit.HOURS)));
    return event;
  }
}
