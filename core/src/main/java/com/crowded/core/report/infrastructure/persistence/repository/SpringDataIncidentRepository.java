package com.crowded.core.report.infrastructure.persistence.repository;

import com.crowded.core.report.infrastructure.persistence.entity.IncidentEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

/** Spring Data access to {@code incident}. */
interface SpringDataIncidentRepository extends JpaRepository<IncidentEntity, UUID> {

  List<IncidentEntity> findByEventIdOrderByCreatedAtDesc(UUID eventId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<IncidentEntity> findForUpdateById(UUID id);
}
