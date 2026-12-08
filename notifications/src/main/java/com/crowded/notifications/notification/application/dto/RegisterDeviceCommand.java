package com.crowded.notifications.notification.application.dto;

import com.crowded.notifications.notification.domain.model.DevicePlatform;
import java.util.UUID;

/** Registers the app installation whose push target is {@code token} for push to {@code userId}. */
public record RegisterDeviceCommand(UUID userId, String token, DevicePlatform platform) {}
