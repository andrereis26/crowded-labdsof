package com.crowded.notifications.notification.application.service;

import com.crowded.notifications.notification.application.dto.RegisterDeviceCommand;
import com.crowded.notifications.notification.application.dto.RegisteredDevice;
import com.crowded.notifications.notification.domain.exception.PushDeviceNotFoundException;
import com.crowded.notifications.notification.domain.model.DeviceToken;
import com.crowded.notifications.notification.domain.model.PushDevice;
import com.crowded.notifications.notification.domain.repository.PushDeviceRepository;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The mobile app's installations that receive push, registered and removed by their participant.
 */
@Service
public class PushDevices {

  private static final Logger log = LoggerFactory.getLogger(PushDevices.class);

  private final PushDeviceRepository devices;
  private final Clock clock;

  PushDevices(PushDeviceRepository devices, Clock clock) {
    this.devices = devices;
    this.clock = clock;
  }

  /**
   * Registers the installation for push to the participant, who signed in on it. A token already
   * known moves to them, so it never pushes to two people.
   *
   * @return the device, for removing it at sign-out
   */
  @Transactional
  public RegisteredDevice register(RegisterDeviceCommand command) {
    DeviceToken token = new DeviceToken(command.token());
    PushDevice device =
        devices
            .findByToken(token)
            .map(
                known -> {
                  known.registerAgain(command.userId(), command.platform(), clock.instant());
                  return known;
                })
            .orElseGet(
                () ->
                    PushDevice.register(
                        command.userId(), token, command.platform(), clock.instant()));
    devices.save(device);
    log.info("User {} registered {} for push", command.userId(), device);
    return new RegisteredDevice(device.getId());
  }

  /**
   * Removes the participant's device, such as when they sign out on it.
   *
   * @throws PushDeviceNotFoundException when it is not the participant's
   */
  @Transactional
  public void remove(UUID userId, UUID deviceId) {
    PushDevice device =
        devices
            .findById(deviceId)
            .filter(found -> found.isOf(userId))
            .orElseThrow(() -> new PushDeviceNotFoundException(deviceId));
    devices.remove(device.getId());
    log.info("User {} removed {} from push", userId, device);
  }
}
