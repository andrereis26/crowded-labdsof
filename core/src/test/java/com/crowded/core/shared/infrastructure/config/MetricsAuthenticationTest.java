package com.crowded.core.shared.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

class MetricsAuthenticationTest {

  private final MetricsAuthentication authentication = new MetricsAuthentication("s3cret");

  @Test
  void acceptsPrometheusWithThePassword() {
    Authentication result =
        authentication.authenticate(
            UsernamePasswordAuthenticationToken.unauthenticated("prometheus", "s3cret"));

    assertThat(result.isAuthenticated()).isTrue();
    assertThat(result.getName()).isEqualTo("prometheus");
    assertThat(result.getCredentials()).isNull();
  }

  @Test
  void refusesAnotherPassword() {
    assertThatThrownBy(
            () ->
                authentication.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated("prometheus", "s3cre")))
        .isInstanceOf(BadCredentialsException.class);
  }

  @Test
  void refusesAnotherUser() {
    assertThatThrownBy(
            () ->
                authentication.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated("admin", "s3cret")))
        .isInstanceOf(BadCredentialsException.class);
  }

  @Test
  void needsAPassword() {
    assertThatThrownBy(() -> new MetricsAuthentication(" "))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
