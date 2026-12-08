package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.domain.model.DeviceToken;
import com.crowded.notifications.notification.domain.model.PushDevice;
import com.crowded.notifications.notification.domain.repository.PushDeviceRepository;
import com.crowded.notifications.notification.infrastructure.persistence.mapper.PushPersistenceMapper;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** {@link PushDeviceRepository} on PostgreSQL. */
@Repository
class PushDeviceRepositoryAdapter implements PushDeviceRepository {

  private final SpringDataPushDeviceRepository devices;
  private final PushPersistenceMapper mapper;

  PushDeviceRepositoryAdapter(
      SpringDataPushDeviceRepository devices, PushPersistenceMapper mapper) {
    this.devices = devices;
    this.mapper = mapper;
  }

  @Override
  @Transactional
  public void save(PushDevice device) {
    devices.upsert(mapper.toEntity(device));
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<PushDevice> findById(UUID id) {
    return devices.findById(id).map(mapper::toDomain);
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<PushDevice> findByToken(DeviceToken token) {
    return devices.findByToken(token.value()).map(mapper::toDomain);
  }

  @Override
  @Transactional(readOnly = true)
  public List<PushDevice> findByUser(UUID userId) {
    return devices.findByUserId(userId).stream().map(mapper::toDomain).toList();
  }

  @Override
  @Transactional
  public void remove(UUID deviceId) {
    devices.deleteDevice(deviceId);
  }
}
