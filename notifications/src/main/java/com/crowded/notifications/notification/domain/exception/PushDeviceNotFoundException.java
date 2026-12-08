package com.crowded.notifications.notification.domain.exception;

import com.crowded.notifications.shared.domain.exception.NotFoundException;
import java.io.Serial;
import java.util.UUID;

/**
 * The caller registered no device with this id. Another participant's device is reported the same
 * way, so its existence is not revealed.
 */
public class PushDeviceNotFoundException extends NotFoundException {

  @Serial private static final long serialVersionUID = 1L;

  public PushDeviceNotFoundException(UUID deviceId) {
    super("DEVICE_NOT_FOUND", "No device " + deviceId + ".");
  }
}
