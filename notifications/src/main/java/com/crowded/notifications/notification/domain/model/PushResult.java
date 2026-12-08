package com.crowded.notifications.notification.domain.model;

/** What FCM answered to one push. */
public enum PushResult {
  /** Accepted for delivery. */
  SENT,
  /** The token no longer names an installation: the device is removed. */
  TOKEN_INVALID,
  /** FCM could not be reached or refused for now: retried later. */
  UNAVAILABLE
}
