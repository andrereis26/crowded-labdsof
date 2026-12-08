package com.crowded.notifications.notification.api.dto;

import com.crowded.notifications.notification.domain.model.NotificationType;
import java.util.UUID;

/** A type as chosen for the event of one of the participant's connections. */
public record EventSettingResponse(
    UUID connectionId, UUID eventId, NotificationType type, boolean enabled) {}
