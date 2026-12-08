package com.crowded.notifications.notification.domain.repository;

import com.crowded.notifications.notification.domain.model.PushMessage;
import com.crowded.notifications.notification.domain.model.PushResult;

/** Hands pushes to the push provider (ADR 0010). */
public interface PushSender {

  /**
   * Sends {@code message} once, without retrying.
   *
   * @return what the provider answered; {@link PushResult#UNAVAILABLE} when it could not be reached
   *     or push is not configured, never an exception
   */
  PushResult send(PushMessage message);
}
