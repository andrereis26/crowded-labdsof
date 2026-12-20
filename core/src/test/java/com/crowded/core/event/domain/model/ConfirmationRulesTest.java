package com.crowded.core.event.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class ConfirmationRulesTest {

  @Test
  void asksTwiceTheAnswersStillMissing() {
    assertThat(ConfirmationRules.DEFAULT.promptsToSend(0)).isEqualTo(16);
    assertThat(ConfirmationRules.DEFAULT.promptsToSend(7)).isEqualTo(2);
    assertThat(ConfirmationRules.DEFAULT.promptsToSend(8)).isZero();
    assertThat(ConfirmationRules.DEFAULT.promptsToSend(12)).isZero();
  }

  @Test
  void spacesOneParticipantsPromptsByTheHourlyLimit() {
    assertThat(ConfirmationRules.DEFAULT.promptInterval()).isEqualTo(Duration.ofMinutes(20));
    assertThat(new ConfirmationRules(500, 8, 1).promptInterval()).isEqualTo(Duration.ofHours(1));
  }
}
