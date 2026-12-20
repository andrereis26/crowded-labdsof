package com.crowded.core.report.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.crowded.core.report.application.service.ConfirmationSampler;
import org.junit.jupiter.api.Test;

class ConfirmationTopUpScheduleTest {

  private final ConfirmationSampler sampler = mock(ConfirmationSampler.class);
  private final ConfirmationTopUpSchedule schedule = new ConfirmationTopUpSchedule(sampler);

  @Test
  void keepsRunningAfterAFailedTopUp() {
    when(sampler.topUp()).thenThrow(new IllegalStateException("database down")).thenReturn(0);

    assertThatCode(schedule::topUp).doesNotThrowAnyException();
    schedule.topUp();

    verify(sampler, times(2)).topUp();
  }
}
