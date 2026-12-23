package com.crowded.notifications.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class OrganizationSurveyTest {

  private static final UUID EVENT = UUID.randomUUID();

  @Test
  void tellsEveryParticipantThatTheOrganizationAsksTheQuestion() {
    assertThat(
            OrganizationSurvey.restore(UUID.randomUUID(), EVENT, " Vens ao concerto? ").describe())
        .isEqualTo(new NotificationText("Pedido urgente da organização", "Vens ao concerto?"));
  }

  @Test
  void belongsToItsEventAndIsEqualByItsId() {
    UUID id = UUID.randomUUID();
    OrganizationSurvey survey = OrganizationSurvey.restore(id, EVENT, "Pergunta?");

    assertThat(survey.isOf(EVENT)).isTrue();
    assertThat(survey.isOf(UUID.randomUUID())).isFalse();
    assertThat(survey.getId()).isEqualTo(id);
    assertThat(survey)
        .isEqualTo(OrganizationSurvey.restore(id, UUID.randomUUID(), "Outra?"))
        .hasSameHashCodeAs(OrganizationSurvey.restore(id, EVENT, "Outra?"))
        .hasToString("OrganizationSurvey[" + id + "]")
        .isNotEqualTo(OrganizationSurvey.restore(UUID.randomUUID(), EVENT, "Pergunta?"));
  }
}
