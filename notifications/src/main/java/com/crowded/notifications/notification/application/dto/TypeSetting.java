package com.crowded.notifications.notification.application.dto;

import com.crowded.notifications.notification.domain.model.NotificationType;

/** Whether a notification type is on for every event the participant has not chosen otherwise. */
public record TypeSetting(NotificationType type, boolean enabled) {}
