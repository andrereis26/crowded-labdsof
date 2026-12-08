package com.crowded.notifications.notification.api.mapper;

import com.crowded.notifications.notification.api.dto.PushDeviceResponse;
import com.crowded.notifications.notification.api.dto.RegisterPushDeviceRequest;
import com.crowded.notifications.notification.application.dto.RegisterDeviceCommand;
import com.crowded.notifications.notification.application.dto.RegisteredDevice;
import java.util.UUID;
import org.mapstruct.Mapper;

/** Maps push device registrations to and from the API. */
@Mapper
public interface PushDeviceApiMapper {

  RegisterDeviceCommand toCommand(UUID userId, RegisterPushDeviceRequest request);

  PushDeviceResponse toResponse(RegisteredDevice device);
}
