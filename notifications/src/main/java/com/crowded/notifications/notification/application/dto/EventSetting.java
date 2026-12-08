package com.crowded.notifications.notification.application.dto;

import com.crowded.notifications.notification.domain.model.NotificationType;
import java.util.UUID;

/** A participant's choice for one type on one of their connections to an event. */
public record EventSetting(
    UUID connectionId, UUID eventId, NotificationType type, boolean enabled) {}
