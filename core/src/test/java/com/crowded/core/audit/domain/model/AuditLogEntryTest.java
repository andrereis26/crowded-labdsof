package com.crowded.core.audit.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuditLogEntryTest {

  private static final UUID ACTOR = UUID.randomUUID();
  private static final UUID ENTITY = UUID.randomUUID();

  @Test
  void needsAnActionAnEntityAndATime() {
    assertThatThrownBy(() -> record(null, "Alert", Instant.EPOCH))
        .isInstanceOf(NullPointerException.class)
        .hasMessage("action");
    assertThatThrownBy(() -> record("ALERT_SENT", null, Instant.EPOCH))
        .isInstanceOf(NullPointerException.class)
        .hasMessage("entityType");
    assertThatThrownBy(() -> record("ALERT_SENT", "Alert", null))
        .isInstanceOf(NullPointerException.class)
        .hasMessage("occurredAt");
  }

  @Test
  void keepsItsDetailsWhateverHappensToTheOnesItWasGiven() {
    Map<String, Object> details = new HashMap<>(Map.of("recipients", 3));
    AuditLogEntry entry =
        AuditLogEntry.record(ACTOR, null, "ALERT_SENT", "Alert", ENTITY, details, Instant.EPOCH);

    details.put("recipients", 0);

    assertThat(entry.getDetails()).containsExactly(Map.entry("recipients", 3));
    assertThatThrownBy(() -> entry.getDetails().clear())
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void restoresAStoredEntryWhoseActorIsGone() {
    UUID id = UUID.randomUUID();
    UUID event = UUID.randomUUID();

    AuditLogEntry entry =
        AuditLogEntry.restore(
            id, null, event, "ALERT_SENT", "Alert", ENTITY, Map.of("recipients", 3), Instant.EPOCH);

    assertThat(entry.getId()).isEqualTo(id);
    assertThat(entry.getActorId()).isNull();
    assertThat(entry.getEventId()).isEqualTo(event);
    assertThat(entry.getAction()).isEqualTo("ALERT_SENT");
    assertThat(entry.getEntityType()).isEqualTo("Alert");
    assertThat(entry.getEntityId()).isEqualTo(ENTITY);
    assertThat(entry.getDetails()).containsExactly(Map.entry("recipients", 3));
    assertThat(entry.getOccurredAt()).isEqualTo(Instant.EPOCH);
  }

  private static AuditLogEntry record(String action, String entityType, Instant now) {
    return AuditLogEntry.record(ACTOR, null, action, entityType, ENTITY, Map.of(), now);
  }
}
