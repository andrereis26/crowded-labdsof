package com.crowded.notifications.notification.infrastructure.persistence.repository;

import java.util.UUID;

/**
 * A participant's connection to an event with one of its stored choices; {@code type} and {@code
 * enabled} are null when the connection has none.
 */
public interface EventSettingRow {

  UUID getConnectionId();

  UUID getEventId();

  String getType();

  Boolean getEnabled();
}
