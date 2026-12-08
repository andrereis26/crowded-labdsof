package com.crowded.notifications.notification.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.crowded.notifications.notification.api.dto.ChangeNotificationSettingRequest;
import com.crowded.notifications.notification.api.dto.EventSettingResponse;
import com.crowded.notifications.notification.api.dto.NotificationSettingResponse;
import com.crowded.notifications.notification.api.dto.NotificationSettingsResponse;
import com.crowded.notifications.notification.api.dto.TypeSettingResponse;
import com.crowded.notifications.notification.api.mapper.NotificationSettingsApiMapperImpl;
import com.crowded.notifications.notification.application.dto.ChangeSettingCommand;
import com.crowded.notifications.notification.application.dto.EventSetting;
import com.crowded.notifications.notification.application.dto.SettingsOverview;
import com.crowded.notifications.notification.application.dto.TypeSetting;
import com.crowded.notifications.notification.application.service.NotificationPreferences;
import com.crowded.notifications.notification.domain.model.NotificationType;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class NotificationSettingsControllerTest {

  private final NotificationPreferences preferences = mock(NotificationPreferences.class);
  private final NotificationSettingsController controller =
      new NotificationSettingsController(preferences, new NotificationSettingsApiMapperImpl());
  private final UUID user = UUID.randomUUID();
  private final Jwt token =
      Jwt.withTokenValue("token").header("alg", "RS256").subject(user.toString()).build();

  @Test
  void readsTheSignedInUsersSettings() {
    UUID connection = UUID.randomUUID();
    UUID event = UUID.randomUUID();
    when(preferences.read(user))
        .thenReturn(
            new SettingsOverview(
                List.of(new TypeSetting(NotificationType.RECOGNITION, false)),
                List.of(
                    new EventSetting(connection, event, NotificationType.OFFICIAL_CHANGE, true))));

    NotificationSettingsResponse response = controller.read(token);

    assertThat(response.defaults())
        .containsExactly(new TypeSettingResponse(NotificationType.RECOGNITION, false));
    assertThat(response.overrides())
        .containsExactly(
            new EventSettingResponse(connection, event, NotificationType.OFFICIAL_CHANGE, true));
  }

  @Test
  void changesASettingOfTheSignedInUserAndAnswersTheChoice() {
    UUID connection = UUID.randomUUID();
    ChangeNotificationSettingRequest request =
        new ChangeNotificationSettingRequest(NotificationType.OPERATIONAL_ALERT, false, connection);

    NotificationSettingResponse response = controller.change(token, request);

    verify(preferences)
        .change(
            new ChangeSettingCommand(user, NotificationType.OPERATIONAL_ALERT, false, connection));
    assertThat(response)
        .isEqualTo(
            new NotificationSettingResponse(NotificationType.OPERATIONAL_ALERT, false, connection));
  }
}
