package com.crowded.core.report.infrastructure.config;

import com.crowded.core.report.application.service.ConfidenceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Lets the confidence of reports decay, so a level that falls reaches the event page in time. */
@Component
class ConfidenceSchedule {

  private static final Logger log = LoggerFactory.getLogger(ConfidenceSchedule.class);

  private final ConfidenceService confidence;

  ConfidenceSchedule(ConfidenceService confidence) {
    this.confidence = confidence;
  }

  @Scheduled(
      fixedDelayString = "${crowded.confidence.decay-interval:PT15S}",
      initialDelayString = "${crowded.confidence.decay-interval:PT15S}")
  void decay() {
    try {
      confidence.decay();
    } catch (RuntimeException e) {
      // The next run tries again; a failure must not stop the schedule.
      log.warn("Could not update the confidence of reports, retrying later", e);
    }
  }
}
