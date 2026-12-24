package com.crowded.core.audit.infrastructure.persistence.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.crowded.core.audit.domain.model.AuditLogEntry;
import com.crowded.core.audit.infrastructure.persistence.entity.AuditLogEntryEntity;
import com.crowded.core.audit.infrastructure.persistence.mapper.AuditLogEntryPersistenceMapperImpl;
import com.crowded.core.shared.infrastructure.persistence.JsonColumnConverter;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class AuditLogRepositoryAdapterTest {

  @Test
  void storesTheEntryWithItsDetailsAsJson() {
    SpringDataAuditLogRepository rows = mock(SpringDataAuditLogRepository.class);
    AuditLogEntry entry =
        AuditLogEntry.record(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "EVENT_CHANGE_PUBLISHED",
            "EventChange",
            UUID.randomUUID(),
            Map.of("type", "CANCELLATION"),
            Instant.EPOCH);

    adapter(rows).save(entry);

    ArgumentCaptor<AuditLogEntryEntity> saved = ArgumentCaptor.forClass(AuditLogEntryEntity.class);
    verify(rows).save(saved.capture());
    AuditLogEntryEntity row = saved.getValue();
    assertThat(row.getId()).isEqualTo(entry.getId());
    assertThat(row.getActorId()).isEqualTo(entry.getActorId());
    assertThat(row.getEventId()).isEqualTo(entry.getEventId());
    assertThat(row.getAction()).isEqualTo("EVENT_CHANGE_PUBLISHED");
    assertThat(row.getEntityType()).isEqualTo("EventChange");
    assertThat(row.getEntityId()).isEqualTo(entry.getEntityId());
    assertThat(row.getDetails()).isEqualTo("{\"type\":\"CANCELLATION\"}");
    assertThat(row.getOccurredAt()).isEqualTo(Instant.EPOCH);
  }

  @Test
  void readsTheEntriesOfAnEventWithTheirDetails() {
    SpringDataAuditLogRepository rows = mock(SpringDataAuditLogRepository.class);
    UUID event = UUID.randomUUID();
    AuditLogEntryEntity row = new AuditLogEntryEntity();
    row.setId(UUID.randomUUID());
    row.setActorId(UUID.randomUUID());
    row.setEventId(event);
    row.setAction("ALERT_SENT");
    row.setEntityType("Alert");
    row.setEntityId(UUID.randomUUID());
    row.setDetails("{\"recipients\":3}");
    row.setOccurredAt(Instant.EPOCH);
    when(rows.findByEventIdOrderByOccurredAtAscIdAsc(event)).thenReturn(List.of(row));

    assertThat(adapter(rows).findByEvent(event))
        .usingRecursiveFieldByFieldElementComparator()
        .containsExactly(
            AuditLogEntry.restore(
                row.getId(),
                row.getActorId(),
                event,
                "ALERT_SENT",
                "Alert",
                row.getEntityId(),
                Map.of("recipients", 3),
                Instant.EPOCH));
  }

  private static AuditLogRepositoryAdapter adapter(SpringDataAuditLogRepository rows) {
    JsonColumnConverter json = new JsonColumnConverter(JsonMapper.builder().build());
    return new AuditLogRepositoryAdapter(rows, new AuditLogEntryPersistenceMapperImpl(json), json);
  }
}
