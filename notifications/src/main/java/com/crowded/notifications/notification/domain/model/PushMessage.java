package com.crowded.notifications.notification.domain.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * What a push carries to a device: the notification's text, and in {@code data} the fields the app
 * needs to open the related item, named as in the notification center's API.
 *
 * @param collapseKey the notification's id: a push sent again replaces the one the phone shows
 *     instead of showing it twice
 */
public record PushMessage(
    DeviceToken to, String collapseKey, String title, String body, Map<String, String> data) {

  public PushMessage {
    Objects.requireNonNull(to, "to");
    Objects.requireNonNull(collapseKey, "collapseKey");
    Objects.requireNonNull(title, "title");
    Objects.requireNonNull(body, "body");
    data = Map.copyOf(data);
  }

  /** The push of {@code notification} to {@code device}. */
  public static PushMessage of(Notification notification, PushDevice device) {
    Map<String, String> data = new LinkedHashMap<>();
    data.put("id", notification.getId().toString());
    data.put("type", notification.getType().name());
    data.put("eventId", notification.getEventId().toString());
    data.put("createdAt", notification.getCreatedAt().toString());
    if (notification.getCauseId() != null) {
      data.put("causeId", notification.getCauseId().toString());
    }
    return new PushMessage(
        device.getToken(),
        notification.getId().toString(),
        notification.getTitle(),
        notification.getBody(),
        data);
  }
}
