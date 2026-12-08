package com.crowded.jobs;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Every request needs a valid JWT (ADR 0005), except the health endpoints, which the container
 * health check and Docker Swarm call without one; the router keeps them inside the Swarm.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

  /**
   * Only Prometheus reads the metrics, with HTTP Basic as the user {@code prometheus} (ADR 0022).
   * Checked before the token chain, so a token does not open them.
   */
  @Bean
  @Order(1)
  SecurityFilterChain metricsFilterChain(
      HttpSecurity http, @Value("${crowded.metrics.password}") String password) throws Exception {
    http.securityMatcher("/actuator/prometheus")
        .authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
        .httpBasic(Customizer.withDefaults())
        .authenticationManager(new MetricsAuthentication(password))
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
    return http.build();
  }

  @Bean
  SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    http.authorizeHttpRequests(
            requests ->
                requests
                    .requestMatchers("/actuator/health", "/actuator/health/**")
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        .oauth2ResourceServer(server -> server.jwt(Customizer.withDefaults()));
    return http.build();
  }
}
