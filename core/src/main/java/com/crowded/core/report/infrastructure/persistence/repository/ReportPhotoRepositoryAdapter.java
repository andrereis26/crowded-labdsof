package com.crowded.core.report.infrastructure.persistence.repository;

import com.crowded.core.report.domain.model.ReportPhoto;
import com.crowded.core.report.domain.repository.ReportPhotoRepository;
import com.crowded.core.report.infrastructure.persistence.mapper.ReportPersistenceMapper;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Repository;

/** {@link ReportPhotoRepository} on PostgreSQL (ADR 0019). */
@Repository
class ReportPhotoRepositoryAdapter implements ReportPhotoRepository {

  private final SpringDataReportPhotoRepository photos;
  private final ReportPersistenceMapper mapper;

  ReportPhotoRepositoryAdapter(
      SpringDataReportPhotoRepository photos, ReportPersistenceMapper mapper) {
    this.photos = photos;
    this.mapper = mapper;
  }

  @Override
  public void add(ReportPhoto photo) {
    photos.save(mapper.toEntity(photo));
  }

  @Override
  public Optional<ReportPhoto> findByReportId(UUID reportId) {
    return photos.findById(reportId).map(mapper::toDomain);
  }

  @Override
  public Set<UUID> findReportsWithPhoto(Collection<UUID> reportIds) {
    return reportIds.isEmpty() ? Set.of() : Set.copyOf(photos.findReportIdsIn(reportIds));
  }

  @Override
  public void removeByReports(Collection<UUID> reportIds) {
    // In one statement, so the photos' bytes are not read.
    photos.deleteAllByIdInBatch(reportIds);
  }
}
