package com.crowded.notifications.notification.infrastructure.persistence.repository;

import java.util.UUID;

/** The columns of Core's {@code incident} that a notification needs. */
public interface IncidentRow {

  UUID getId();

  UUID getEventId();

  String getStatus();
}
