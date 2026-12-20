package com.crowded.notifications.notification.infrastructure.persistence.mapper;

import com.crowded.notifications.notification.domain.model.ReportToConfirm;
import com.crowded.notifications.notification.infrastructure.persistence.entity.ReportEntity;
import org.mapstruct.Mapper;

/** Maps the reports read from Core's {@code report}. */
@Mapper
public interface ReportToConfirmPersistenceMapper {

  default ReportToConfirm toDomain(ReportEntity entity) {
    return ReportToConfirm.restore(
        entity.getId(),
        entity.getEventId(),
        entity.getCategoryCode(),
        entity.getCategoryName(),
        entity.getCrowdLevel(),
        entity.getQueuePoint(),
        entity.getWaitMinutes());
  }
}
