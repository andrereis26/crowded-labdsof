package com.crowded.core.audit.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.crowded.core.audit.domain.model.AuditLogEntry;
import com.crowded.core.audit.domain.repository.AuditLogRepository;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.user.application.service.AdministratorGuard;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuditLogQueryServiceTest {

  private static final UUID CALLER = UUID.randomUUID();
  private static final UUID EVENT = UUID.randomUUID();

  private final AdministratorGuard guard = mock(AdministratorGuard.class);
  private final AuditLogRepository entries = mock(AuditLogRepository.class);
  private final AuditLogQueryService service = new AuditLogQueryService(guard, entries);

  @Test
  void givesAnAdministratorTheEntriesOfTheEvent() {
    AuditLogEntry entry =
        AuditLogEntry.record(
            UUID.randomUUID(),
            EVENT,
            "ALERT_SENT",
            "Alert",
            UUID.randomUUID(),
            Map.of(),
            Instant.EPOCH);
    when(entries.findByEvent(EVENT)).thenReturn(List.of(entry));

    assertThat(service.listByEvent(CALLER, EVENT)).containsExactly(entry);
    verify(guard).require(CALLER);
  }

  @Test
  void refusesAnyoneElseBeforeReadingAnything() {
    doThrow(new NotAllowedException("ADMINISTRATOR_ONLY", "No.")).when(guard).require(CALLER);

    assertThatThrownBy(() -> service.listByEvent(CALLER, EVENT))
        .isInstanceOf(NotAllowedException.class);
    verifyNoInteractions(entries);
  }
}
