package com.crowded.core.report.infrastructure.persistence.repository;

import com.crowded.core.report.infrastructure.persistence.entity.ReportPhotoEntity;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface SpringDataReportPhotoRepository extends JpaRepository<ReportPhotoEntity, UUID> {

  /** Only the ids, so the photos' bytes are not read. */
  @Query("SELECT p.reportId FROM ReportPhotoEntity p WHERE p.reportId IN :reportIds")
  List<UUID> findReportIdsIn(@Param("reportIds") Collection<UUID> reportIds);
}
