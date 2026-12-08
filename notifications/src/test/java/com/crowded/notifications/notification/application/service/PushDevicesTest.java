package com.crowded.notifications.notification.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.crowded.notifications.notification.application.dto.RegisterDeviceCommand;
import com.crowded.notifications.notification.domain.exception.PushDeviceNotFoundException;
import com.crowded.notifications.notification.domain.model.DevicePlatform;
import com.crowded.notifications.notification.domain.model.DeviceToken;
import com.crowded.notifications.notification.domain.model.PushDevice;
import com.crowded.notifications.shared.domain.exception.RuleViolationException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PushDevicesTest {

  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
  private static final UUID ANA = UUID.randomUUID();
  private static final UUID BRUNO = UUID.randomUUID();

  private final InMemoryPush push = new InMemoryPush();
  private final PushDevices devices = new PushDevices(push, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void registersTheParticipantsDevice() {
    UUID id =
        devices
            .register(new RegisterDeviceCommand(ANA, "token-1", DevicePlatform.ANDROID))
            .deviceId();

    PushDevice device = push.devices.get(id);
    assertThat(device.isOf(ANA)).isTrue();
    assertThat(device.getToken()).isEqualTo(new DeviceToken("token-1"));
    assertThat(device.getRegisteredAt()).isEqualTo(NOW);
  }

  @Test
  void registeringAKnownTokenAgainKeepsOneDeviceForWhoeverSignedInLast() {
    UUID first =
        devices
            .register(new RegisterDeviceCommand(ANA, "token-1", DevicePlatform.ANDROID))
            .deviceId();

    UUID second =
        devices
            .register(new RegisterDeviceCommand(BRUNO, "token-1", DevicePlatform.ANDROID))
            .deviceId();

    assertThat(second).isEqualTo(first);
    assertThat(push.devices).hasSize(1);
    assertThat(push.findByUser(BRUNO)).hasSize(1);
    assertThat(push.findByUser(ANA)).isEmpty();
  }

  @Test
  void refusesAnInvalidToken() {
    assertThatThrownBy(
            () ->
                devices.register(new RegisterDeviceCommand(ANA, "with space", DevicePlatform.IOS)))
        .isInstanceOf(RuleViolationException.class);
    assertThat(push.devices).isEmpty();
  }

  @Test
  void removesTheParticipantsOwnDeviceOnly() {
    UUID id =
        devices
            .register(new RegisterDeviceCommand(ANA, "token-1", DevicePlatform.ANDROID))
            .deviceId();

    assertThatThrownBy(() -> devices.remove(BRUNO, id))
        .isInstanceOf(PushDeviceNotFoundException.class)
        .extracting("code")
        .isEqualTo("DEVICE_NOT_FOUND");
    assertThat(push.devices).containsKey(id);

    devices.remove(ANA, id);

    assertThat(push.devices).isEmpty();
    assertThatThrownBy(() -> devices.remove(ANA, id))
        .isInstanceOf(PushDeviceNotFoundException.class);
  }
}
