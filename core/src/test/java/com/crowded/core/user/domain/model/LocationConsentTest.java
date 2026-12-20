package com.crowded.core.user.domain.model;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class LocationConsentTest {

  @Test
  void saysWhenItWasGivenOrWithdrawn() {
    assertThatThrownBy(() -> new LocationConsent(true, null))
        .isInstanceOf(NullPointerException.class);
  }
}
