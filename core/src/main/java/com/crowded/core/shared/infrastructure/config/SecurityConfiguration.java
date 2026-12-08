package com.crowded.core.shared.infrastructure.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Every request needs a valid JWT (ADR 0005), from the {@code Authorization} header or the
 * browser's session cookie (ADR 0021), except the {@code /auth} endpoints that start, refresh or
 * end a session, and the health endpoints, which the container health check and Docker Swarm call
 * without one; the router keeps them inside the Swarm. Spring's CSRF tokens stay off: the cookies
 * are {@code SameSite=Strict}, and a filter refuses changes from another origin (ADR 0021).
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {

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
                    .requestMatchers(
                        HttpMethod.POST,
                        "/auth/register",
                        "/auth/login",
                        "/auth/password",
                        "/auth/refresh",
                        "/auth/logout")
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        .csrf(csrf -> csrf.disable())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .oauth2ResourceServer(server -> server.jwt(Customizer.withDefaults()));
    return http.build();
  }
}
