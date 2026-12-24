package com.crowded.core.audit.api.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.core.audit.api.dto.AuditLogEntryResponse;
import com.crowded.core.audit.domain.model.AuditLogEntry;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuditLogApiMapperTest {

  @Test
  void mapsWhoDidWhatAndWhen() {
    AuditLogEntry entry =
        AuditLogEntry.record(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "INCIDENT_RESOLVED",
            "Incident",
            UUID.randomUUID(),
            Map.of("previousStatus", "OPEN"),
            Instant.EPOCH);

    assertThat(new AuditLogApiMapperImpl().toResponses(List.of(entry)))
        .containsExactly(
            new AuditLogEntryResponse(
                entry.getId(),
                Instant.EPOCH,
                entry.getActorId(),
                "INCIDENT_RESOLVED",
                "Incident",
                entry.getEntityId(),
                Map.of("previousStatus", "OPEN")));
  }
}
