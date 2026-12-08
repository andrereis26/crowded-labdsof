package com.crowded.notifications.notification.api.dto;

import java.util.UUID;

/** A registered device; the app removes it by this id when its participant signs out. */
public record PushDeviceResponse(UUID deviceId) {}
