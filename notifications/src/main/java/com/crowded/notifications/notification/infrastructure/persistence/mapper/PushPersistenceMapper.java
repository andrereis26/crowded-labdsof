package com.crowded.notifications.notification.infrastructure.persistence.mapper;

import com.crowded.notifications.notification.domain.model.DeviceToken;
import com.crowded.notifications.notification.domain.model.PushDelivery;
import com.crowded.notifications.notification.domain.model.PushDevice;
import com.crowded.notifications.notification.infrastructure.persistence.entity.PushDeliveryEntity;
import com.crowded.notifications.notification.infrastructure.persistence.entity.PushDeviceEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Maps push devices and deliveries to and from their rows. */
@Mapper
public interface PushPersistenceMapper {

  @Mapping(target = "token", source = "token.value")
  PushDeviceEntity toEntity(PushDevice device);

  PushDeliveryEntity toEntity(PushDelivery delivery);

  default PushDevice toDomain(PushDeviceEntity row) {
    return PushDevice.restore(
        row.getId(),
        row.getUserId(),
        new DeviceToken(row.getToken()),
        row.getPlatform(),
        row.getRegisteredAt());
  }

  default PushDelivery toDomain(PushDeliveryEntity row) {
    return PushDelivery.restore(
        row.getId(),
        row.getNotificationId(),
        row.getDeviceId(),
        row.getStatus(),
        row.getAttempts(),
        row.getNextAttemptAt(),
        row.getSentAt());
  }
}
