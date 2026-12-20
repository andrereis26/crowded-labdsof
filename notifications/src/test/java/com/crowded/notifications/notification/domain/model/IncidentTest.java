package com.crowded.notifications.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class IncidentTest {

  private static final UUID EVENT = UUID.randomUUID();

  @Test
  void tellsTheReporterThatTheOrganizationIsHandlingIt() {
    assertThat(Incident.restore(UUID.randomUUID(), EVENT, false).describe())
        .isEqualTo(
            new NotificationText(
                "Reporte em análise",
                "A organização viu o que reportaste e está a tratar do assunto."));
  }

  @Test
  void tellsTheReporterThatItWasResolved() {
    assertThat(Incident.restore(UUID.randomUUID(), EVENT, true).describe())
        .isEqualTo(
            new NotificationText(
                "Reporte resolvido",
                "A organização resolveu a situação que reportaste. Obrigado por ajudares."));
  }

  @Test
  void belongsToItsEventAndIsEqualByItsId() {
    UUID id = UUID.randomUUID();
    Incident incident = Incident.restore(id, EVENT, false);

    assertThat(incident.isOf(EVENT)).isTrue();
    assertThat(incident.isOf(UUID.randomUUID())).isFalse();
    assertThat(incident)
        .isEqualTo(Incident.restore(id, UUID.randomUUID(), true))
        .hasSameHashCodeAs(Incident.restore(id, EVENT, true))
        .isNotEqualTo(Incident.restore(UUID.randomUUID(), EVENT, false));
  }
}
