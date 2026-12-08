package com.crowded.core.shared.infrastructure.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

/**
 * Accepts only Prometheus, the user {@code prometheus} with the metrics password (ADR 0022). The
 * password is compared in constant time, so the time of a refusal tells nothing about it.
 */
final class MetricsAuthentication implements AuthenticationManager {

  static final String USERNAME = "prometheus";

  private final byte[] password;

  MetricsAuthentication(String password) {
    if (password == null || password.isBlank()) {
      throw new IllegalArgumentException("The metrics password is required");
    }
    this.password = password.getBytes(StandardCharsets.UTF_8);
  }

  @Override
  public Authentication authenticate(Authentication request) {
    boolean valid =
        USERNAME.equals(request.getName())
            && request.getCredentials() instanceof String given
            && MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8), password);
    if (!valid) {
      throw new BadCredentialsException("Wrong metrics credentials");
    }
    return UsernamePasswordAuthenticationToken.authenticated(USERNAME, null, List.of());
  }
}
