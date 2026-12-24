package com.crowded.jobs.report.infrastructure.config;

import com.crowded.jobs.report.domain.exception.AiUnavailableException;
import com.crowded.jobs.report.domain.repository.SimilarReportFinder;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The AI model that compares reports (ADR 0026): Groq when its API key is configured. Without one,
 * reports are grouped by rules.
 */
@Configuration(proxyBeanMethods = false)
class GroupingConfiguration {

  @Bean
  SimilarReportFinder similarReportFinder(
      @Value("${crowded.ai.groq.url}") String url,
      @Value("${crowded.ai.groq.api-key:}") String apiKey,
      @Value("${crowded.ai.groq.model}") String model,
      @Value("${crowded.ai.grouping-timeout:5s}") Duration timeout,
      MeterRegistry meters) {
    if (apiKey.isBlank()) {
      return (report, candidates) -> {
        throw new AiUnavailableException("No AI provider is configured", null);
      };
    }
    return new GroqSimilarReportFinder(url, apiKey.strip(), model, timeout, meters);
  }
}
