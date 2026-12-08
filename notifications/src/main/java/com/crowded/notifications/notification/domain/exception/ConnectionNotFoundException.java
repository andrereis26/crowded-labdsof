package com.crowded.notifications.notification.domain.exception;

import com.crowded.notifications.shared.domain.exception.NotFoundException;
import java.io.Serial;
import java.util.UUID;

/**
 * The caller has no connection to an event with this id. Another participant's connection is
 * reported the same way, so its existence is not revealed.
 */
public class ConnectionNotFoundException extends NotFoundException {

  @Serial private static final long serialVersionUID = 1L;

  public ConnectionNotFoundException(UUID connectionId) {
    super("CONNECTION_NOT_FOUND", "No connection " + connectionId + ".");
  }
}
