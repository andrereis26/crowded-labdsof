package com.crowded.notifications.notification.application.dto;

import com.crowded.notifications.notification.domain.model.PushDelivery;
import com.crowded.notifications.notification.domain.model.PushMessage;

/** A claimed attempt of {@code delivery}, and the message it sends. */
public record PendingPush(PushDelivery delivery, PushMessage message) {}
