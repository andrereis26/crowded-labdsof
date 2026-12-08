package com.crowded.notifications;

import java.io.IOException;
import java.io.InputStream;
import java.security.interfaces.RSAPublicKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Every request needs a valid, unrevoked JWT (ADR 0004, ADR 0005), from the {@code Authorization}
 * header or the browser's session cookie (ADR 0021), except the health endpoints, which the
 * container health check and Docker Swarm call without one; the router keeps them inside the Swarm.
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
        // The session cookie is SameSite=Strict and OriginCheckFilter refuses changes from
        // another origin (ADR 0021), so Spring's CSRF tokens stay off, as in Core.
        .csrf(csrf -> csrf.disable())
        .oauth2ResourceServer(server -> server.jwt(Customizer.withDefaults()));
    return http.build();
  }

  /**
   * Checks every token's signature, expiry and revocation (ADR 0004, ADR 0005). Replaces the
   * decoder Spring Boot would build from the same public key.
   */
  @Bean
  JwtDecoder jwtDecoder(
      @Value("${spring.security.oauth2.resourceserver.jwt.public-key-location}") Resource publicKey,
      StringRedisTemplate redis)
      throws IOException {
    RSAPublicKey key;
    try (InputStream in = publicKey.getInputStream()) {
      key = RsaKeyConverters.x509().convert(in);
    }
    NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(key).build();
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefault(), new RevokedTokenValidator(redis)));
    return decoder;
  }
}
