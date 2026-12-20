package com.crowded.notifications.notification.infrastructure.persistence.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.crowded.notifications.notification.domain.model.ReportToConfirm;
import com.crowded.notifications.notification.infrastructure.persistence.entity.ReportEntity;
import com.crowded.notifications.notification.infrastructure.persistence.mapper.ReportToConfirmPersistenceMapperImpl;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReportToConfirmRepositoryAdapterTest {

  private final SpringDataReportToConfirmRepository rows =
      mock(SpringDataReportToConfirmRepository.class);
  private final ReportToConfirmRepositoryAdapter reports =
      new ReportToConfirmRepositoryAdapter(rows, new ReportToConfirmPersistenceMapperImpl());

  @Test
  void readsWhatWasReported() {
    UUID id = UUID.randomUUID();
    UUID eventId = UUID.randomUUID();
    ReportEntity row = mock(ReportEntity.class);
    when(row.getId()).thenReturn(id);
    when(row.getEventId()).thenReturn(eventId);
    when(row.getCategoryCode()).thenReturn("QUEUE_LENGTH");
    when(row.getCategoryName()).thenReturn("Fila");
    when(row.getQueuePoint()).thenReturn("Porta C");
    when(row.getWaitMinutes()).thenReturn(30);
    when(rows.findById(id)).thenReturn(Optional.of(row));

    assertThat(reports.findById(id))
        .get()
        .usingRecursiveComparison()
        .isEqualTo(
            ReportToConfirm.restore(id, eventId, "QUEUE_LENGTH", "Fila", null, "Porta C", 30));
  }

  @Test
  void findsNothingForAnUnknownReport() {
    UUID id = UUID.randomUUID();
    when(rows.findById(id)).thenReturn(Optional.empty());

    assertThat(reports.findById(id)).isEmpty();
  }
}
