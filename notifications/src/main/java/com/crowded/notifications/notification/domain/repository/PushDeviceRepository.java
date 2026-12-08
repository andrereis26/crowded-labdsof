package com.crowded.notifications.notification.domain.repository;

import com.crowded.notifications.notification.domain.model.DeviceToken;
import com.crowded.notifications.notification.domain.model.PushDevice;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The devices registered for push. */
public interface PushDeviceRepository {

  /** Stores a new device, or the new owner of a known one. */
  void save(PushDevice device);

  /** The device with this id, whoever registered it; empty when there is none. */
  Optional<PushDevice> findById(UUID id);

  /** The device the app registered with {@code token}; empty when there is none. */
  Optional<PushDevice> findByToken(DeviceToken token);

  /** The devices of {@code userId}; empty when there are none. */
  List<PushDevice> findByUser(UUID userId);

  /** Removes the device and its pending pushes; nothing when it is already gone. */
  void remove(UUID deviceId);
}
