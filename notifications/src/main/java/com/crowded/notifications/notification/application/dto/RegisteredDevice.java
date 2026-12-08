package com.crowded.notifications.notification.application.dto;

import java.util.UUID;

/** The device a registration created or moved, removed by its id at sign-out. */
public record RegisteredDevice(UUID deviceId) {}
