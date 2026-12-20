package com.crowded.notifications.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReportToConfirmTest {

  private static final UUID EVENT = UUID.randomUUID();

  @Test
  void asksAboutWhatWasReportedWithoutWhoOrTheirWords() {
    assertThat(body("CROWD_LEVEL", "Lotação", "HIGH", null, null))
        .isEqualTo("Muita gente. Responde Sim ou Não.");
    assertThat(body("QUEUE_LENGTH", "Fila", null, "Bar principal", null))
        .isEqualTo("Fila · Bar principal. Responde Sim ou Não.");
    assertThat(body("ACCESSIBILITY_BARRIER", "Acessibilidade", null, null, null))
        .isEqualTo("Acessibilidade. Responde Sim ou Não.");
  }

  @Test
  void belongsToItsEvent() {
    ReportToConfirm report = report("ON_SITE_PROBLEM", "Problema no recinto", null, null, null);

    assertThat(report.isOf(EVENT)).isTrue();
    assertThat(report.isOf(UUID.randomUUID())).isFalse();
    assertThat(report.describe().title()).isEqualTo("Confirmas isto?");
  }

  private static String body(
      String code, String name, String crowd, String point, Integer minutes) {
    return report(code, name, crowd, point, minutes).describe().body();
  }

  private static ReportToConfirm report(
      String code, String name, String crowd, String point, Integer minutes) {
    return ReportToConfirm.restore(UUID.randomUUID(), EVENT, code, name, crowd, point, minutes);
  }
}
