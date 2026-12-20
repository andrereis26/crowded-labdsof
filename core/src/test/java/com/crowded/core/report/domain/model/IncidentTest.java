package com.crowded.core.report.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.DomainException;
import com.crowded.core.shared.domain.exception.RuleViolationException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class IncidentTest {

  private static final Instant NOW = Instant.parse("2026-12-12T21:00:00Z");

  @Test
  void keepsWhenItWasResolved() {
    Incident incident = incident(IncidentStatus.OPEN);

    incident.moveTo(IncidentStatus.ACKNOWLEDGED, NOW.minusSeconds(60));
    assertThat(incident.isResolved()).isFalse();
    assertThat(incident.getResolvedAt()).isNull();
    assertThat(incident.resolvedAfter(NOW.minusSeconds(600))).isNull();

    incident.moveTo(IncidentStatus.RESOLVED, NOW);
    assertThat(incident.isResolved()).isTrue();
    assertThat(incident.getResolvedAt()).isEqualTo(NOW);
    assertThat(incident.resolvedAfter(NOW.minusSeconds(1080))).isEqualTo(Duration.ofMinutes(18));
    // A report sent after the resolution, from a clock a little ahead, never shows a negative time.
    assertThat(incident.resolvedAfter(NOW.plusSeconds(5))).isEqualTo(Duration.ZERO);
  }

  @Test
  void isAcknowledgedThenResolved() {
    Incident incident = incident(IncidentStatus.OPEN);

    incident.moveTo(IncidentStatus.ACKNOWLEDGED, NOW);
    assertThat(incident.getStatus()).isEqualTo(IncidentStatus.ACKNOWLEDGED);
    incident.moveTo(IncidentStatus.RESOLVED, NOW);
    assertThat(incident.getStatus()).isEqualTo(IncidentStatus.RESOLVED);
  }

  @Test
  void canBeResolvedWithoutBeingAcknowledged() {
    Incident incident = incident(IncidentStatus.OPEN);

    incident.moveTo(IncidentStatus.RESOLVED, NOW);

    assertThat(incident.getStatus()).isEqualTo(IncidentStatus.RESOLVED);
  }

  @Test
  void isAcknowledgedOnlyWhileOpen() {
    for (IncidentStatus status :
        new IncidentStatus[] {IncidentStatus.ACKNOWLEDGED, IncidentStatus.RESOLVED}) {
      Incident incident = incident(status);

      refused(
          () -> incident.moveTo(IncidentStatus.ACKNOWLEDGED, NOW),
          ConflictException.class,
          "INCIDENT_NOT_OPEN");
      assertThat(incident.getStatus()).isEqualTo(status);
    }
  }

  @Test
  void isResolvedOnce() {
    Incident incident = incident(IncidentStatus.RESOLVED);

    refused(
        () -> incident.moveTo(IncidentStatus.RESOLVED, NOW),
        ConflictException.class,
        "INCIDENT_ALREADY_RESOLVED");
  }

  @Test
  void neverGoesBackToOpen() {
    for (IncidentStatus status : IncidentStatus.values()) {
      Incident incident = incident(status);

      refused(
          () -> incident.moveTo(IncidentStatus.OPEN, NOW),
          RuleViolationException.class,
          "INCIDENT_STATUS_INVALID");
      assertThat(incident.getStatus()).isEqualTo(status);
    }
  }

  @Test
  void isEqualByItsId() {
    Incident incident = incident(IncidentStatus.OPEN);
    Incident same =
        Incident.restore(
            incident.getId(),
            UUID.randomUUID(),
            "Outro",
            IncidentStatus.RESOLVED,
            GroupingMethod.MANUAL_SPLIT,
            Instant.EPOCH,
            Instant.EPOCH);

    assertThat(incident)
        .isEqualTo(same)
        .hasSameHashCodeAs(same)
        .isNotEqualTo(incident(IncidentStatus.OPEN));
  }

  private static void refused(Runnable action, Class<? extends DomainException> type, String code) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(type, e -> assertThat(e.getCode()).isEqualTo(code));
  }

  private static Incident incident(IncidentStatus status) {
    return Incident.restore(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "Fila longa na Porta C",
        status,
        GroupingMethod.AI_SIMILARITY,
        Instant.parse("2026-12-12T20:00:00Z"),
        null);
  }
}
