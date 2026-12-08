package com.crowded.notifications.notification.api.controller;

import com.crowded.notifications.notification.api.dto.ChangeNotificationSettingRequest;
import com.crowded.notifications.notification.api.dto.NotificationSettingResponse;
import com.crowded.notifications.notification.api.dto.NotificationSettingsResponse;
import com.crowded.notifications.notification.api.mapper.NotificationSettingsApiMapper;
import com.crowded.notifications.notification.application.service.NotificationPreferences;
import com.crowded.notifications.shared.api.controller.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user's notification settings (API Outline, Notification center). */
@RestController
public class NotificationSettingsController {

  private final NotificationPreferences preferences;
  private final NotificationSettingsApiMapper mapper;

  NotificationSettingsController(
      NotificationPreferences preferences, NotificationSettingsApiMapper mapper) {
    this.preferences = preferences;
    this.mapper = mapper;
  }

  /** Every type as set for all events, and the choices made for one event. */
  @GetMapping("/notifications/settings")
  public NotificationSettingsResponse read(@AuthenticationPrincipal Jwt token) {
    return mapper.toResponse(preferences.read(CurrentUser.id(token)));
  }

  /**
   * Turns a type on or off for every event or, with a connection, for its event. The client asks
   * for confirmation before turning off official changes or operational alerts.
   */
  @PutMapping("/notifications/settings")
  public NotificationSettingResponse change(
      @AuthenticationPrincipal Jwt token,
      @Valid @RequestBody ChangeNotificationSettingRequest request) {
    preferences.change(mapper.toCommand(CurrentUser.id(token), request));
    return mapper.toResponse(request);
  }
}
