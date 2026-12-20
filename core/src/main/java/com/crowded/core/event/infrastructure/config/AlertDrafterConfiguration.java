package com.crowded.core.event.infrastructure.config;

import com.crowded.core.event.domain.repository.AlertDrafter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The AI model for alert drafts (ADR 0025): Groq when its API key is configured. Without one, every
 * draft fails and the member writes the alert by hand.
 */
@Configuration(proxyBeanMethods = false)
class AlertDrafterConfiguration {

  @Bean
  AlertDrafter alertDrafter(
      @Value("${crowded.ai.groq.url}") String url,
      @Value("${crowded.ai.groq.api-key:}") String apiKey,
      @Value("${crowded.ai.groq.model}") String model,
      @Value("${crowded.ai.alert-draft-timeout:10s}") Duration timeout,
      MeterRegistry meters) {
    if (apiKey.isBlank()) {
      return (brief, facts) -> {
        throw new IllegalStateException("No AI provider is configured");
      };
    }
    return new GroqAlertDrafter(url, apiKey.strip(), model, timeout, meters);
  }
}
