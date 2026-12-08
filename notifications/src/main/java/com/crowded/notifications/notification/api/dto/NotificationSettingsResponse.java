package com.crowded.notifications.notification.api.dto;

import java.util.List;

/** {@code GET /notifications/settings}: every type for all events, and the per-event choices. */
public record NotificationSettingsResponse(
    List<TypeSettingResponse> defaults, List<EventSettingResponse> overrides) {

  public NotificationSettingsResponse {
    defaults = List.copyOf(defaults);
    overrides = List.copyOf(overrides);
  }
}
