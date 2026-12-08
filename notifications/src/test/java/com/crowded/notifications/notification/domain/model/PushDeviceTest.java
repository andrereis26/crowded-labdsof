package com.crowded.notifications.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PushDeviceTest {

  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
  private static final UUID ANA = UUID.randomUUID();
  private static final UUID BRUNO = UUID.randomUUID();
  private static final DeviceToken TOKEN = new DeviceToken("token-1");

  @Test
  void isRegisteredForItsParticipant() {
    PushDevice device = PushDevice.register(ANA, TOKEN, DevicePlatform.ANDROID, NOW);

    assertThat(device.isOf(ANA)).isTrue();
    assertThat(device.isOf(BRUNO)).isFalse();
    assertThat(device.getToken()).isEqualTo(TOKEN);
    assertThat(device.getPlatform()).isEqualTo(DevicePlatform.ANDROID);
    assertThat(device.getRegisteredAt()).isEqualTo(NOW);
  }

  @Test
  void movesToWhoeverSignsInOnItNext() {
    PushDevice device = PushDevice.register(ANA, TOKEN, DevicePlatform.ANDROID, NOW);
    Instant later = NOW.plusSeconds(60);

    device.registerAgain(BRUNO, DevicePlatform.IOS, later);

    assertThat(device.isOf(BRUNO)).isTrue();
    assertThat(device.isOf(ANA)).isFalse();
    assertThat(device.getUserId()).isEqualTo(BRUNO);
    assertThat(device.getPlatform()).isEqualTo(DevicePlatform.IOS);
    assertThat(device.getRegisteredAt()).isEqualTo(later);
    assertThat(device.getToken()).isEqualTo(TOKEN);
  }

  @Test
  void isTheSameDeviceWhenItHasTheSameId() {
    PushDevice device = PushDevice.register(ANA, TOKEN, DevicePlatform.ANDROID, NOW);
    PushDevice stored =
        PushDevice.restore(device.getId(), BRUNO, TOKEN, DevicePlatform.IOS, NOW.plusSeconds(1));

    assertThat(stored).isEqualTo(device).hasSameHashCodeAs(device);
    assertThat(PushDevice.register(ANA, TOKEN, DevicePlatform.ANDROID, NOW)).isNotEqualTo(device);
    assertThat(device.toString()).contains("ANDROID").doesNotContain("token-1");
  }
}
