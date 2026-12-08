package com.crowded.notifications.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.crowded.notifications.shared.domain.exception.RuleViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DeviceTokenTest {

  @Test
  void keepsAnFcmToken() {
    String value = "fGk3:APA91bH-x_y";

    assertThat(new DeviceToken(value).value()).isEqualTo(value);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " ", "two words", "line\nbreak"})
  void refusesABlankTokenOrOneWithSpaces(String value) {
    assertThatThrownBy(() -> new DeviceToken(value))
        .isInstanceOf(RuleViolationException.class)
        .extracting("code")
        .isEqualTo("INVALID_DEVICE_TOKEN");
  }

  @Test
  void refusesATokenLongerThanAnyFromFcm() {
    assertThat(new DeviceToken("a".repeat(DeviceToken.MAX_LENGTH)).value())
        .hasSize(DeviceToken.MAX_LENGTH);
    assertThatThrownBy(() -> new DeviceToken("a".repeat(DeviceToken.MAX_LENGTH + 1)))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void neverShowsTheWholeTokenInALog() {
    DeviceToken token = new DeviceToken("abcdefghijklmnop");

    assertThat(token.toString()).isEqualTo("abcdefgh…").doesNotContain("ijklmnop");
    assertThat(new DeviceToken("abc").toString()).isEqualTo("abc…");
  }
}
