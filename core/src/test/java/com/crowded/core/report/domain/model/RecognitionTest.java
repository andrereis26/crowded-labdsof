package com.crowded.core.report.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.crowded.core.shared.domain.exception.RuleViolationException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecognitionTest {

  private static final Instant NOW = Instant.parse("2026-12-12T21:00:00Z");

  @Test
  void neverReachesANegativeNumberOfPeople() {
    assertThatThrownBy(
            () ->
                Recognition.restore(
                    UUID.randomUUID(), UUID.randomUUID(), RecognitionImpact.ALERT_SENT, -1, NOW))
        .isInstanceOfSatisfying(
            RuleViolationException.class,
            e -> assertThat(e.getCode()).isEqualTo("REACHED_USERS_INVALID"));
  }

  @Test
  void isEqualByItsId() {
    Recognition recognition =
        Recognition.restore(
            UUID.randomUUID(), UUID.randomUUID(), RecognitionImpact.HELPFUL, null, NOW);
    Recognition same =
        Recognition.restore(
            recognition.getId(), UUID.randomUUID(), RecognitionImpact.ALERT_SENT, 3, NOW);

    assertThat(recognition)
        .isEqualTo(same)
        .hasSameHashCodeAs(same)
        .isNotEqualTo(
            Recognition.restore(
                UUID.randomUUID(), recognition.getReportId(), RecognitionImpact.HELPFUL, null, NOW))
        .hasToString("Recognition[" + recognition.getId() + ", HELPFUL]");
  }
}
