package com.crowded.core.report.infrastructure.persistence.repository;

import com.crowded.core.report.domain.model.Recognition;
import com.crowded.core.report.domain.repository.RecognitionRepository;
import com.crowded.core.report.infrastructure.persistence.mapper.ReportPersistenceMapper;
import com.crowded.core.shared.domain.exception.ConflictException;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

/** {@link RecognitionRepository} on PostgreSQL. */
@Repository
class RecognitionRepositoryAdapter implements RecognitionRepository {

  private final SpringDataRecognitionRepository recognitions;
  private final ReportPersistenceMapper mapper;

  RecognitionRepositoryAdapter(
      SpringDataRecognitionRepository recognitions, ReportPersistenceMapper mapper) {
    this.recognitions = recognitions;
    this.mapper = mapper;
  }

  @Override
  public void add(Recognition recognition) {
    try {
      // Flushed now, so two members marking the same report at once fail here (report_id).
      recognitions.saveAndFlush(mapper.toEntity(recognition));
    } catch (DataIntegrityViolationException e) {
      throw new ConflictException(
          "ALREADY_RECOGNIZED", "This report was already marked as helpful.");
    }
  }

  @Override
  public boolean existsForReport(UUID reportId) {
    return recognitions.existsByReportId(reportId);
  }

  @Override
  public List<Recognition> findByReports(Collection<UUID> reportIds) {
    if (reportIds.isEmpty()) {
      return List.of();
    }
    return recognitions.findByReportIdIn(reportIds).stream().map(mapper::toDomain).toList();
  }

  @Override
  public void removeByReports(Collection<UUID> reportIds) {
    recognitions.deleteByReportIdIn(reportIds);
  }
}
