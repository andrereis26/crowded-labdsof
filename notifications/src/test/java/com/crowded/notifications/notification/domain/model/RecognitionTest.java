package com.crowded.notifications.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecognitionTest {

  private static final UUID EVENT = UUID.randomUUID();

  @Test
  void tellsTheReporterHowSoonTheProblemWasResolvedAndWhomTheAlertReached() {
    assertThat(recognition("INCIDENT_RESOLVED", 1240, Duration.ofMinutes(18)).describe())
        .isEqualTo(
            new NotificationText(
                "O teu reporte ajudou",
                "A organização marcou o teu reporte como útil: o problema foi resolvido em 18 min."
                    + " Um alerta chegou a 1\u00A0240 pessoas."));
    assertThat(recognition("INCIDENT_RESOLVED", null, null).describe().body())
        .isEqualTo("A organização marcou o teu reporte como útil: o problema foi resolvido.");
    assertThat(recognition("INCIDENT_RESOLVED", 0, Duration.ofSeconds(20)).describe().body())
        .isEqualTo(
            "A organização marcou o teu reporte como útil: o problema foi resolvido em 1 min.");
  }

  @Test
  void tellsTheReporterWhomTheAlertReached() {
    assertThat(recognition("ALERT_SENT", 1, null).describe().body())
        .isEqualTo("A organização marcou o teu reporte como útil e enviou um alerta a 1 pessoa.");
    assertThat(recognition("ALERT_SENT", 1234567, null).describe().body())
        .endsWith("1\u00A0234\u00A0567 pessoas.");
  }

  @Test
  void thanksTheReporterWhenThereIsNoOutcomeYet() {
    assertThat(recognition("HELPFUL", null, null).describe().body())
        .isEqualTo(
            "A organização marcou o teu reporte como útil. Obrigado por ajudares quem está no"
                + " evento contigo.");
  }

  @Test
  void belongsToTheEventOfItsReport() {
    Recognition recognition = recognition("HELPFUL", null, null);

    assertThat(recognition.isOf(EVENT)).isTrue();
    assertThat(recognition.isOf(UUID.randomUUID())).isFalse();
    assertThat(recognition)
        .isEqualTo(
            Recognition.restore(recognition.getId(), UUID.randomUUID(), "ALERT_SENT", 3, null))
        .isNotEqualTo(recognition("HELPFUL", null, null))
        .hasToString("Recognition[" + recognition.getId() + ", HELPFUL]");
    assertThat(recognition.hashCode()).isEqualTo(recognition.getId().hashCode());
  }

  private static Recognition recognition(String impact, Integer reached, Duration resolvedAfter) {
    return Recognition.restore(UUID.randomUUID(), EVENT, impact, reached, resolvedAfter);
  }
}
