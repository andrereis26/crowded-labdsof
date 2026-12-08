package com.crowded.notifications.notification.api.dto;

import com.crowded.notifications.notification.domain.model.DevicePlatform;
import com.crowded.notifications.notification.domain.model.DeviceToken;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * {@code POST /notifications/devices}.
 *
 * @param token the app installation's Firebase Installation ID, its push target
 */
public record RegisterPushDeviceRequest(
    @NotBlank @Size(max = DeviceToken.MAX_LENGTH) String token, @NotNull DevicePlatform platform) {}
