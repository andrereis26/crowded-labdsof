package com.crowded.core.report.infrastructure.persistence.repository;

import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.model.ReportDescription;
import com.crowded.core.report.domain.repository.ReportRepository;
import com.crowded.core.report.infrastructure.persistence.entity.ReportEntity;
import com.crowded.core.report.infrastructure.persistence.mapper.ReportPersistenceMapper;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

/** {@link ReportRepository} on PostgreSQL. */
@Repository
class ReportRepositoryAdapter implements ReportRepository {

  private final SpringDataReportRepository reports;
  private final ReportPersistenceMapper mapper;

  ReportRepositoryAdapter(SpringDataReportRepository reports, ReportPersistenceMapper mapper) {
    this.reports = reports;
    this.mapper = mapper;
  }

  @Override
  public void add(Report report) {
    // Written at once, so its photo can refer to it in the same transaction.
    reports.saveAndFlush(mapper.toEntity(report));
  }

  @Override
  public Optional<Report> findById(UUID id) {
    return reports.findById(id).map(mapper::toDomain);
  }

  @Override
  public void updateConfidence(Report report) {
    ReportEntity entity = reports.findById(report.getId()).orElseThrow();
    entity.setConfidenceScore(report.getConfidence().score());
    entity.setConfidenceLevel(report.getConfidence().level());
    entity.setConfidenceComputedAt(report.getConfidence().computedAt());
    reports.saveAndFlush(entity);
  }

  @Override
  public void updateAnonymized(Report report) {
    ReportDescription description = report.getDescription();
    reports.updateAnonymized(report.getId(), description == null ? null : description.text());
  }

  @Override
  public List<Report> lockUngrouped(Collection<UUID> ids) {
    if (ids.isEmpty()) {
      return List.of();
    }
    return reports.lockUngrouped(ids).stream().map(mapper::toDomain).toList();
  }

  @Override
  public void updateIncident(Report report) {
    ReportEntity entity = reports.findById(report.getId()).orElseThrow();
    entity.setIncidentId(report.getIncidentId());
    reports.saveAndFlush(entity);
  }

  @Override
  public Optional<Report> lockById(UUID id) {
    return reports.lockById(id).map(mapper::toDomain);
  }

  @Override
  public List<Report> lockConfident() {
    return reports.lockConfident().stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<Report> lockReportedSince(Instant since) {
    return reports.lockReportedSince(since).stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<Report> findAllById(Collection<UUID> ids) {
    if (ids.isEmpty()) {
      return List.of();
    }
    return reports.findAllById(ids).stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<Report> findByReporter(UUID reporterId) {
    return reports.findByReporterIdOrderByReportedAtDesc(reporterId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<Report> findByIncidents(Collection<UUID> incidentIds) {
    if (incidentIds.isEmpty()) {
      return List.of();
    }
    return reports.findByIncidentIdInOrderByReportedAt(incidentIds).stream()
        .map(mapper::toDomain)
        .toList();
  }
}
