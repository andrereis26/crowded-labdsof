package com.crowded.notifications.notification.api.dto;

import com.crowded.notifications.notification.domain.model.NotificationType;
import java.util.UUID;

/** The choice as stored. */
public record NotificationSettingResponse(
    NotificationType type, boolean enabled, UUID connectionId) {}
