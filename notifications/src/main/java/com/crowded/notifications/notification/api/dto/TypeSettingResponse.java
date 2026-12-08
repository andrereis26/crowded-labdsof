package com.crowded.notifications.notification.api.dto;

import com.crowded.notifications.notification.domain.model.NotificationType;

/** A type as set for every event. */
public record TypeSettingResponse(NotificationType type, boolean enabled) {}
