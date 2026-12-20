package com.crowded.notifications.notification.infrastructure.persistence.mapper;

import com.crowded.notifications.notification.domain.model.Incident;
import com.crowded.notifications.notification.infrastructure.persistence.repository.IncidentRow;
import org.mapstruct.Mapper;

/** Maps the incidents read from Core's {@code incident}. */
@Mapper
public interface IncidentPersistenceMapper {

  default Incident toDomain(IncidentRow row) {
    return Incident.restore(row.getId(), row.getEventId(), "RESOLVED".equals(row.getStatus()));
  }
}
