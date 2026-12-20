package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.domain.model.ReportToConfirm;
import com.crowded.notifications.notification.domain.repository.ReportToConfirmRepository;
import com.crowded.notifications.notification.infrastructure.persistence.mapper.ReportToConfirmPersistenceMapper;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** {@link ReportToConfirmRepository} on Core's {@code report} in PostgreSQL. */
@Repository
class ReportToConfirmRepositoryAdapter implements ReportToConfirmRepository {

  private final SpringDataReportToConfirmRepository reports;
  private final ReportToConfirmPersistenceMapper mapper;

  ReportToConfirmRepositoryAdapter(
      SpringDataReportToConfirmRepository reports, ReportToConfirmPersistenceMapper mapper) {
    this.reports = reports;
    this.mapper = mapper;
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<ReportToConfirm> findById(UUID reportId) {
    return reports.findById(reportId).map(mapper::toDomain);
  }
}
