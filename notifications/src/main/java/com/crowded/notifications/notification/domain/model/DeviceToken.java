package com.crowded.notifications.notification.domain.model;

import com.crowded.notifications.shared.domain.exception.RuleViolationException;
import java.util.Objects;

/**
 * What FCM sends an app installation's pushes to: its Firebase Installation ID. A personal device
 * identifier, so it is never written to the logs whole.
 */
public record DeviceToken(String value) {

  /** Longer than any identifier FCM issues, short enough to refuse junk. */
  public static final int MAX_LENGTH = 4096;

  public DeviceToken {
    Objects.requireNonNull(value, "value");
    if (value.isBlank()
        || value.length() > MAX_LENGTH
        || value.chars().anyMatch(Character::isWhitespace)) {
      throw new RuleViolationException(
          "INVALID_DEVICE_TOKEN",
          "A device token is 1 to " + MAX_LENGTH + " characters, without spaces.");
    }
  }

  /** The start of the token only, enough to tell devices apart in a log. */
  @Override
  public String toString() {
    return value.substring(0, Math.min(8, value.length())) + "…";
  }
}
