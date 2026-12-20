package com.crowded.core.report.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class ConfidenceRulesTest {

  private final ConfidenceRules rules = ConfidenceRules.DEFAULT;

  @Test
  void classifiesAScoreAsLowMediumOrHigh() {
    assertThat(rules.levelOf(0)).isEqualTo(ConfidenceLevel.LOW);
    assertThat(rules.levelOf(0.339)).isEqualTo(ConfidenceLevel.LOW);
    assertThat(rules.levelOf(0.34)).isEqualTo(ConfidenceLevel.MEDIUM);
    assertThat(rules.levelOf(0.669)).isEqualTo(ConfidenceLevel.MEDIUM);
    assertThat(rules.levelOf(0.67)).isEqualTo(ConfidenceLevel.HIGH);
    assertThat(rules.levelOf(1)).isEqualTo(ConfidenceLevel.HIGH);
  }

  @Test
  void halvesAScoreEachHalfLife() {
    assertThat(rules.decay(0.8, Duration.ZERO)).isEqualTo(0.8);
    assertThat(rules.decay(0.8, Duration.ofMinutes(30))).isEqualTo(0.4);
    assertThat(rules.decay(0.8, Duration.ofMinutes(60))).isEqualTo(0.2);
    assertThat(rules.decay(0.8, Duration.ofMinutes(-5))).isEqualTo(0.8);
  }

  @Test
  void refusesARuleThatCannotWork() {
    assertThatThrownBy(() -> new ConfidenceRules(Duration.ZERO, 0.3, 0.6))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new ConfidenceRules(Duration.ofMinutes(30), 0, 0.6))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new ConfidenceRules(Duration.ofMinutes(30), 0.6, 0.6))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new ConfidenceRules(Duration.ofMinutes(30), 0.3, 1.1))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
