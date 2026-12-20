package com.crowded.notifications.notification.infrastructure.persistence.repository;

import java.time.Instant;
import java.util.UUID;

/** The columns of Core's {@code recognition}, its report and incident that a notification needs. */
public interface RecognitionRow {

  UUID getId();

  UUID getEventId();

  String getImpact();

  Integer getReachedUsers();

  Instant getReportedAt();

  Instant getResolvedAt();
}
