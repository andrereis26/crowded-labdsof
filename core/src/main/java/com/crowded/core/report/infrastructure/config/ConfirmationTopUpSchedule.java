package com.crowded.core.report.infrastructure.config;

import com.crowded.core.report.application.service.ConfirmationSampler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Asks more participants, every few minutes, about the recent reports that still lack answers,
 * since many of those asked never answer.
 */
@Component
class ConfirmationTopUpSchedule {

  private static final Logger log = LoggerFactory.getLogger(ConfirmationTopUpSchedule.class);

  private final ConfirmationSampler sampler;

  ConfirmationTopUpSchedule(ConfirmationSampler sampler) {
    this.sampler = sampler;
  }

  @Scheduled(
      fixedDelayString = "${crowded.confirmations.top-up-interval:PT2M}",
      initialDelayString = "${crowded.confirmations.top-up-interval:PT2M}")
  void topUp() {
    try {
      sampler.topUp();
    } catch (RuntimeException e) {
      // The next run tries again; a failure must not stop the schedule.
      log.warn("Could not ask for more confirmations, retrying later", e);
    }
  }
}
