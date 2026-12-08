package com.crowded.notifications.notification.api.controller;

import com.crowded.notifications.notification.api.dto.PushDeviceResponse;
import com.crowded.notifications.notification.api.dto.RegisterPushDeviceRequest;
import com.crowded.notifications.notification.api.mapper.PushDeviceApiMapper;
import com.crowded.notifications.notification.application.service.PushDevices;
import com.crowded.notifications.shared.api.controller.CurrentUser;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The mobile app's registration for push (API Outline, Notification center; ADR 0010). */
@RestController
public class PushDeviceController {

  private final PushDevices devices;
  private final PushDeviceApiMapper mapper;

  PushDeviceController(PushDevices devices, PushDeviceApiMapper mapper) {
    this.devices = devices;
    this.mapper = mapper;
  }

  /** Registers the app installation after sign-in, again whenever the app starts. */
  @PostMapping("/notifications/devices")
  public PushDeviceResponse register(
      @AuthenticationPrincipal Jwt token, @Valid @RequestBody RegisterPushDeviceRequest request) {
    return mapper.toResponse(devices.register(mapper.toCommand(CurrentUser.id(token), request)));
  }

  /** Removes it at sign-out, so the phone receives no more pushes for the participant. */
  @DeleteMapping("/notifications/devices/{deviceId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void remove(@AuthenticationPrincipal Jwt token, @PathVariable UUID deviceId) {
    devices.remove(CurrentUser.id(token), deviceId);
  }
}
