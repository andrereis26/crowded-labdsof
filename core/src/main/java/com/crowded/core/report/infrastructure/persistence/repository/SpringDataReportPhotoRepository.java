package com.crowded.core.report.infrastructure.persistence.repository;

import com.crowded.core.report.infrastructure.persistence.entity.ReportPhotoEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface SpringDataReportPhotoRepository extends JpaRepository<ReportPhotoEntity, UUID> {}
