package com.crowded.notifications.notification.infrastructure.persistence.mapper;

import com.crowded.notifications.notification.domain.model.Recognition;
import com.crowded.notifications.notification.infrastructure.persistence.repository.RecognitionRow;
import java.time.Duration;
import org.mapstruct.Mapper;

/** Maps the recognitions read from Core's {@code recognition}. */
@Mapper
public interface RecognitionPersistenceMapper {

  default Recognition toDomain(RecognitionRow row) {
    Duration resolvedAfter =
        row.getResolvedAt() == null
            ? null
            : Duration.between(row.getReportedAt(), row.getResolvedAt());
    return Recognition.restore(
        row.getId(),
        row.getEventId(),
        row.getImpact(),
        row.getReachedUsers(),
        resolvedAfter == null || resolvedAfter.isNegative() ? null : resolvedAfter);
  }
}
