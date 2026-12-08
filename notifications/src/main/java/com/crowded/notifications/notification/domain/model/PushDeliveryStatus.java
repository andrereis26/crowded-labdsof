package com.crowded.notifications.notification.domain.model;

/** Where a push stands. */
public enum PushDeliveryStatus {
  /** Waiting for its next attempt. */
  PENDING,
  /** FCM accepted it. */
  SENT,
  /** Every attempt failed; the notification center still has it. */
  FAILED
}
