package com.crowded.core.report.infrastructure.config;

import com.crowded.core.report.domain.model.ConfidenceRules;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Sets how a report's confidence decays and where its levels start, from {@code
 * crowded.confidence}.
 */
@Configuration
class ConfidenceConfiguration {

  @Bean
  ConfidenceRules confidenceRules(
      @Value("${crowded.confidence.half-life}") Duration halfLife,
      @Value("${crowded.confidence.medium-from}") double mediumFrom,
      @Value("${crowded.confidence.high-from}") double highFrom) {
    return new ConfidenceRules(halfLife, mediumFrom, highFrom);
  }
}
