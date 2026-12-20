package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.infrastructure.persistence.entity.ReportEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Spring Data access to Core's {@code report}. */
interface SpringDataReportToConfirmRepository extends Repository<ReportEntity, UUID> {

  Optional<ReportEntity> findById(UUID id);
}
