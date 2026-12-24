package com.crowded.core.report.infrastructure.persistence.repository;

import com.crowded.core.report.infrastructure.persistence.entity.RecognitionEntity;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access to {@code recognition}. */
interface SpringDataRecognitionRepository extends JpaRepository<RecognitionEntity, UUID> {

  boolean existsByReportId(UUID reportId);

  List<RecognitionEntity> findByReportIdIn(Collection<UUID> reportIds);

  void deleteByReportIdIn(Collection<UUID> reportIds);
}
