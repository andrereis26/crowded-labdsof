package com.crowded.notifications.notification.application.dto;

import java.util.List;

/**
 * A participant's notification settings.
 *
 * @param defaults every type, as set for all events
 * @param overrides only the choices made for one event
 */
public record SettingsOverview(List<TypeSetting> defaults, List<EventSetting> overrides) {

  public SettingsOverview {
    defaults = List.copyOf(defaults);
    overrides = List.copyOf(overrides);
  }
}
