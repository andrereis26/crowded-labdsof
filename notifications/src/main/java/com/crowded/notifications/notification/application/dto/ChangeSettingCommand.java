package com.crowded.notifications.notification.application.dto;

import com.crowded.notifications.notification.domain.model.NotificationType;
import java.util.UUID;

/**
 * Turns a type on or off for a participant.
 *
 * @param connectionId the connection to the event the choice is for; null for every event
 */
public record ChangeSettingCommand(
    UUID userId, NotificationType type, boolean enabled, UUID connectionId) {}
