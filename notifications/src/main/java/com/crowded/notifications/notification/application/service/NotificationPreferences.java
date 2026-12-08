package com.crowded.notifications.notification.application.service;

import com.crowded.notifications.notification.application.dto.ChangeSettingCommand;
import com.crowded.notifications.notification.application.dto.EventSetting;
import com.crowded.notifications.notification.application.dto.SettingsOverview;
import com.crowded.notifications.notification.application.dto.TypeSetting;
import com.crowded.notifications.notification.domain.exception.ConnectionNotFoundException;
import com.crowded.notifications.notification.domain.model.EventNotificationSettings;
import com.crowded.notifications.notification.domain.model.NotificationSettings;
import com.crowded.notifications.notification.domain.model.NotificationType;
import com.crowded.notifications.notification.domain.repository.EventNotificationSettingsRepository;
import com.crowded.notifications.notification.domain.repository.NotificationSettingsRepository;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which notifications a participant receives, for every event and per event. Only the participant
 * reads or changes them (SR-003).
 */
@Service
public class NotificationPreferences {

  private static final Logger log = LoggerFactory.getLogger(NotificationPreferences.class);

  private final NotificationSettingsRepository overall;
  private final EventNotificationSettingsRepository perEvent;

  NotificationPreferences(
      NotificationSettingsRepository overall, EventNotificationSettingsRepository perEvent) {
    this.overall = overall;
    this.perEvent = perEvent;
  }

  /** Every type as set for all events, and the choices made for one event. */
  @Transactional(readOnly = true)
  public SettingsOverview read(UUID userId) {
    NotificationSettings settings = overall.findByUser(userId);
    List<TypeSetting> defaults =
        Arrays.stream(NotificationType.values())
            .map(type -> new TypeSetting(type, settings.isOn(type)))
            .toList();
    List<EventSetting> overrides = new ArrayList<>();
    for (EventNotificationSettings event : perEvent.findByUser(userId)) {
      for (NotificationType type : NotificationType.values()) {
        event
            .choiceFor(type)
            .ifPresent(
                enabled -> {
                  for (UUID connectionId : event.getConnectionIds()) {
                    overrides.add(
                        new EventSetting(connectionId, event.getEventId(), type, enabled));
                  }
                });
      }
    }
    return new SettingsOverview(defaults, overrides);
  }

  /**
   * Turns a type on or off for every event, or for the event of {@code command.connectionId()}. An
   * event's own choice is kept when the overall one changes.
   *
   * @throws ConnectionNotFoundException when the connection is not the participant's
   */
  @Transactional
  public void change(ChangeSettingCommand command) {
    if (command.connectionId() == null) {
      NotificationSettings settings = overall.findByUser(command.userId());
      apply(command, settings::turnOn, settings::turnOff);
      overall.save(settings);
    } else {
      EventNotificationSettings settings =
          perEvent
              .findByConnection(command.userId(), command.connectionId())
              .orElseThrow(() -> new ConnectionNotFoundException(command.connectionId()));
      apply(command, settings::turnOn, settings::turnOff);
      perEvent.save(settings);
    }
    log.info(
        "User {} turned {} {} for {}",
        command.userId(),
        command.enabled() ? "on" : "off",
        command.type(),
        command.connectionId() == null ? "every event" : "connection " + command.connectionId());
  }

  private static void apply(
      ChangeSettingCommand command,
      Consumer<NotificationType> turnOn,
      Consumer<NotificationType> turnOff) {
    if (command.enabled()) {
      turnOn.accept(command.type());
    } else {
      turnOff.accept(command.type());
    }
  }
}
