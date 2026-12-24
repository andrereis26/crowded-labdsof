package com.crowded.jobs.report.infrastructure.persistence.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class AiBudgetRepositoryAdapterTest {

  private static final UUID EVENT = UUID.randomUUID();
  private static final String KEY = "rate-limit:report-grouping:" + EVENT;
  private static final Duration HOUR = Duration.ofHours(1);

  private final StringRedisTemplate redis = mock(StringRedisTemplate.class);

  @SuppressWarnings("unchecked")
  private final ValueOperations<String, String> values = mock(ValueOperations.class);

  private final AiBudgetRepositoryAdapter budget = new AiBudgetRepositoryAdapter(redis, 2);

  @BeforeEach
  void countInRedis() {
    when(redis.opsForValue()).thenReturn(values);
  }

  @Test
  void allowsTheLimitInTheHourTheFirstRequestStarts() {
    when(values.increment(KEY)).thenReturn(1L, 2L, 3L);
    when(redis.getExpire(KEY)).thenReturn(1200L);

    assertThat(budget.tryTake(EVENT)).isTrue();
    assertThat(budget.tryTake(EVENT)).isTrue();
    assertThat(budget.tryTake(EVENT)).isFalse();
    verify(redis, times(1)).expire(KEY, HOUR);
  }

  @Test
  void givesACounterLeftWithoutExpiryOne() {
    when(values.increment(KEY)).thenReturn(3L);
    when(redis.getExpire(KEY)).thenReturn(-1L);

    assertThat(budget.tryTake(EVENT)).isFalse();
    verify(redis).expire(KEY, HOUR);
  }

  @Test
  void allowsNothingWhileRedisIsDown() {
    when(values.increment(KEY)).thenThrow(new RedisConnectionFailureException("down"));

    assertThat(budget.tryTake(EVENT)).isFalse();
    verify(redis, never()).expire(KEY, HOUR);
  }
}
