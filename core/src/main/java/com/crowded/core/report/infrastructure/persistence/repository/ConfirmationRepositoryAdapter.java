package com.crowded.core.report.infrastructure.persistence.repository;

import com.crowded.core.report.domain.model.Confirmation;
import com.crowded.core.report.domain.model.ConfirmationAnswer;
import com.crowded.core.report.domain.model.ConfirmationTally;
import com.crowded.core.report.domain.repository.ConfirmationRepository;
import com.crowded.core.report.infrastructure.persistence.mapper.ReportPersistenceMapper;
import com.crowded.core.shared.domain.exception.ConflictException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

/** {@link ConfirmationRepository} on PostgreSQL. */
@Repository
class ConfirmationRepositoryAdapter implements ConfirmationRepository {

  private final SpringDataConfirmationRepository confirmations;
  private final ReportPersistenceMapper mapper;

  ConfirmationRepositoryAdapter(
      SpringDataConfirmationRepository confirmations, ReportPersistenceMapper mapper) {
    this.confirmations = confirmations;
    this.mapper = mapper;
  }

  @Override
  public void add(Confirmation confirmation) {
    try {
      // Flushed now, so a second answer sent at the same time fails here (report_id, user_id).
      confirmations.saveAndFlush(mapper.toEntity(confirmation));
    } catch (DataIntegrityViolationException e) {
      throw new ConflictException("ALREADY_ANSWERED", "You already answered about this report.");
    }
  }

  @Override
  public Optional<ConfirmationAnswer> findAnswer(UUID reportId, UUID userId) {
    return confirmations.findAnswer(reportId, userId);
  }

  @Override
  public ConfirmationTally tally(UUID reportId) {
    return new ConfirmationTally(
        confirmations.countAnswers(reportId, ConfirmationAnswer.YES),
        confirmations.countAnswers(reportId, ConfirmationAnswer.NO),
        confirmations.lastAnsweredAt(reportId));
  }

  @Override
  public int countByReport(UUID reportId) {
    return confirmations.countByReportId(reportId);
  }
}
