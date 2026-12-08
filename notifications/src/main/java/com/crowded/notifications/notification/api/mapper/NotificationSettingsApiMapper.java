package com.crowded.notifications.notification.api.mapper;

import com.crowded.notifications.notification.api.dto.ChangeNotificationSettingRequest;
import com.crowded.notifications.notification.api.dto.NotificationSettingResponse;
import com.crowded.notifications.notification.api.dto.NotificationSettingsResponse;
import com.crowded.notifications.notification.application.dto.ChangeSettingCommand;
import com.crowded.notifications.notification.application.dto.SettingsOverview;
import java.util.UUID;
import org.mapstruct.Mapper;

/** Maps the notification settings to and from the API. */
@Mapper
public interface NotificationSettingsApiMapper {

  NotificationSettingsResponse toResponse(SettingsOverview overview);

  ChangeSettingCommand toCommand(UUID userId, ChangeNotificationSettingRequest request);

  NotificationSettingResponse toResponse(ChangeNotificationSettingRequest request);
}
