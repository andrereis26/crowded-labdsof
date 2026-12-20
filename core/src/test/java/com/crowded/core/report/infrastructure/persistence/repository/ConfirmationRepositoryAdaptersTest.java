package com.crowded.core.report.infrastructure.persistence.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.crowded.core.report.domain.model.Confirmation;
import com.crowded.core.report.domain.model.ConfirmationAnswer;
import com.crowded.core.report.infrastructure.persistence.entity.ConfirmationEntity;
import com.crowded.core.report.infrastructure.persistence.entity.ConfirmationPromptEntity;
import com.crowded.core.report.infrastructure.persistence.mapper.ReportPersistenceMapperImpl;
import com.crowded.core.shared.domain.exception.ConflictException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

class ConfirmationRepositoryAdaptersTest {

  private static final Instant NOW = Instant.parse("2026-12-20T21:00:00Z");

  private final SpringDataConfirmationRepository confirmationRows =
      mock(SpringDataConfirmationRepository.class);
  private final SpringDataConfirmationPromptRepository promptRows =
      mock(SpringDataConfirmationPromptRepository.class);
  private final ConfirmationRepositoryAdapter confirmations =
      new ConfirmationRepositoryAdapter(confirmationRows, new ReportPersistenceMapperImpl());
  private final ConfirmationPromptRepositoryAdapter prompts =
      new ConfirmationPromptRepositoryAdapter(promptRows);

  @Test
  void storesAnAnswerAsItsRowAndReadsAnswersBack() {
    Confirmation answer = confirmation();
    ArgumentCaptor<ConfirmationEntity> row = ArgumentCaptor.forClass(ConfirmationEntity.class);
    UUID reportId = answer.getReportId();
    when(confirmationRows.findAnswer(reportId, answer.getUserId()))
        .thenReturn(Optional.of(ConfirmationAnswer.YES));
    when(confirmationRows.countByReportId(reportId)).thenReturn(3);

    confirmations.add(answer);

    verify(confirmationRows).saveAndFlush(row.capture());
    assertThat(row.getValue().getId()).isEqualTo(answer.getId());
    assertThat(row.getValue().getReportId()).isEqualTo(reportId);
    assertThat(row.getValue().getUserId()).isEqualTo(answer.getUserId());
    assertThat(row.getValue().getAnswer()).isEqualTo(ConfirmationAnswer.YES);
    assertThat(row.getValue().getAnsweredAt()).isEqualTo(NOW);
    assertThat(row.getValue().isLocationVerified()).isTrue();
    assertThat(confirmations.findAnswer(reportId, answer.getUserId()))
        .contains(ConfirmationAnswer.YES);
    assertThat(confirmations.countByReport(reportId)).isEqualTo(3);
  }

  @Test
  void refusesASecondAnswerSentAtTheSameTime() {
    when(confirmationRows.saveAndFlush(any()))
        .thenThrow(new DataIntegrityViolationException("confirmation_report_id_user_id_key"));

    assertThatThrownBy(() -> confirmations.add(confirmation()))
        .isInstanceOf(ConflictException.class)
        .hasFieldOrPropertyWithValue("code", "ALREADY_ANSWERED");
  }

  @Test
  void recordsWhoWasAskedAndPicksWhoIsNext() {
    UUID event = UUID.randomUUID();
    UUID report = UUID.randomUUID();
    UUID reporter = UUID.randomUUID();
    UUID asked = UUID.randomUUID();
    when(promptRows.existsByReportIdAndUserId(report, asked)).thenReturn(true);
    when(promptRows.pickCandidates(event, report, reporter, NOW, 4)).thenReturn(List.of(asked));
    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<ConfirmationPromptEntity>> rows = ArgumentCaptor.forClass(List.class);

    prompts.addAll(report, List.of(asked), NOW);

    verify(promptRows).saveAll(rows.capture());
    ConfirmationPromptEntity row = rows.getValue().get(0);
    assertThat(row.getReportId()).isEqualTo(report);
    assertThat(row.getUserId()).isEqualTo(asked);
    assertThat(row.getPromptedAt()).isEqualTo(NOW);
    assertThat(prompts.wasAsked(report, asked)).isTrue();
    assertThat(prompts.pickCandidates(event, report, reporter, NOW, 4)).containsExactly(asked);
  }

  /** An answer as the domain hands it to the adapter. */
  private static Confirmation confirmation() {
    Confirmation answer = mock(Confirmation.class);
    when(answer.getId()).thenReturn(UUID.randomUUID());
    when(answer.getReportId()).thenReturn(UUID.randomUUID());
    when(answer.getUserId()).thenReturn(UUID.randomUUID());
    when(answer.getAnswer()).thenReturn(ConfirmationAnswer.YES);
    when(answer.getAnsweredAt()).thenReturn(NOW);
    when(answer.isLocationVerified()).thenReturn(true);
    return answer;
  }
}
