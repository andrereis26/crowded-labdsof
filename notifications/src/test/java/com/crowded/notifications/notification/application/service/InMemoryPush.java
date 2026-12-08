package com.crowded.notifications.notification.application.service;

import com.crowded.notifications.notification.domain.model.DeviceToken;
import com.crowded.notifications.notification.domain.model.PushDelivery;
import com.crowded.notifications.notification.domain.model.PushDevice;
import com.crowded.notifications.notification.domain.repository.PushDeliveryRepository;
import com.crowded.notifications.notification.domain.repository.PushDeviceRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Push devices and deliveries in memory, keeping the ports' contracts: one device per token, and
 * removing a device removes its pushes, as the foreign key does.
 */
final class InMemoryPush implements PushDeviceRepository, PushDeliveryRepository {

  final Map<UUID, PushDevice> devices = new LinkedHashMap<>();
  final Map<UUID, PushDelivery> deliveries = new LinkedHashMap<>();

  @Override
  public void save(PushDevice device) {
    devices.values().removeIf(d -> d.getToken().equals(device.getToken()) && !d.equals(device));
    devices.put(device.getId(), device);
  }

  @Override
  public Optional<PushDevice> findById(UUID id) {
    return Optional.ofNullable(devices.get(id));
  }

  @Override
  public Optional<PushDevice> findByToken(DeviceToken token) {
    return devices.values().stream().filter(d -> d.getToken().equals(token)).findFirst();
  }

  @Override
  public List<PushDevice> findByUser(UUID userId) {
    return devices.values().stream().filter(d -> d.isOf(userId)).toList();
  }

  @Override
  public void remove(UUID deviceId) {
    devices.remove(deviceId);
    deliveries.values().removeIf(d -> d.getDeviceId().equals(deviceId));
  }

  @Override
  public void addAll(List<PushDelivery> added) {
    added.forEach(d -> deliveries.put(d.getId(), d));
  }

  @Override
  public List<PushDelivery> lockDue(Instant now, int limit) {
    return deliveries.values().stream()
        .filter(d -> d.isDue(now))
        .sorted(Comparator.comparing(PushDelivery::getNextAttemptAt))
        .limit(limit)
        .toList();
  }

  @Override
  public void save(PushDelivery delivery) {
    deliveries.computeIfPresent(delivery.getId(), (id, stored) -> delivery);
  }
}
