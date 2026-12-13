package com.crowded.core.report.infrastructure.persistence.repository;

import com.crowded.core.report.infrastructure.persistence.entity.ReportEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface SpringDataReportRepository extends JpaRepository<ReportEntity, UUID> {}
