package com.crowded.core.report.infrastructure.persistence.repository;

import com.crowded.core.report.infrastructure.persistence.entity.ReportEntity;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;

interface SpringDataReportRepository extends JpaRepository<ReportEntity, UUID> {

  @NativeQuery(
      "SELECT * FROM report WHERE reported_at >= :since ORDER BY reported_at"
          + " FOR UPDATE SKIP LOCKED")
  List<ReportEntity> lockReportedSince(Instant since);

  @NativeQuery(
      "SELECT * FROM report WHERE confidence_level <> 'LOW' ORDER BY reported_at"
          + " FOR UPDATE SKIP LOCKED")
  List<ReportEntity> lockConfident();

  @NativeQuery("SELECT * FROM report WHERE id = :id FOR UPDATE")
  Optional<ReportEntity> lockById(UUID id);

  /** Only these columns, so it does not undo a confidence computed meanwhile. */
  @Modifying
  @Query(
      "update ReportEntity r set r.reporterId = null, r.description = :description"
          + " where r.id = :id")
  void updateAnonymized(UUID id, String description);

  @NativeQuery(
      "SELECT * FROM report WHERE id IN (:ids) AND incident_id IS NULL"
          + " ORDER BY reported_at, id FOR UPDATE")
  List<ReportEntity> lockUngrouped(Collection<UUID> ids);

  List<ReportEntity> findByReporterIdOrderByReportedAtDesc(UUID reporterId);

  List<ReportEntity> findByIncidentIdInOrderByReportedAt(Collection<UUID> incidentIds);
}
