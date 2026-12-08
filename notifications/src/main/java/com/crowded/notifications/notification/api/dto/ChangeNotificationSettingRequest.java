package com.crowded.notifications.notification.api.dto;

import com.crowded.notifications.notification.domain.model.NotificationType;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * {@code PUT /notifications/settings}.
 *
 * @param connectionId the connection to the event the choice is for; absent for every event
 */
public record ChangeNotificationSettingRequest(
    @NotNull NotificationType type, @NotNull Boolean enabled, UUID connectionId) {}
