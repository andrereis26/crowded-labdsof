package com.crowded.notifications.notification.application.dto;

/** What became of one attempt, counted on the operational dashboard. */
public enum PushOutcome {
  SENT,
  /** Failed; tried again later. */
  RETRYING,
  /** Failed for the last time. */
  ABANDONED,
  /** The provider no longer knows the token, so the device was removed. */
  DEVICE_REMOVED
}
