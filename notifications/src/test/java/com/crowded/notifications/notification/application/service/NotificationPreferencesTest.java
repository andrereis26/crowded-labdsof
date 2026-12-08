package com.crowded.notifications.notification.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NotificationPreferencesTest {

  private static final UUID ANA = UUID.randomUUID();
  private static final UUID EVENT = UUID.randomUUID();
  private static final UUID TICKET = UUID.randomUUID();
  private static final UUID SECOND_TICKET = UUID.randomUUID();

  private final InMemoryOverall overall = new InMemoryOverall();
  private final InMemoryPerEvent perEvent = new InMemoryPerEvent();
  private final NotificationPreferences preferences =
      new NotificationPreferences(overall, perEvent);

  @Test
  void everyTypeIsOnForAParticipantWhoChangedNothing() {
    SettingsOverview overview = preferences.read(ANA);

    assertThat(overview.defaults())
        .hasSize(NotificationType.values().length)
        .allMatch(TypeSetting::enabled);
    assertThat(overview.overrides()).isEmpty();
  }

  @Test
  void turningATypeOffForEveryEventIsStored() {
    preferences.change(
        new ChangeSettingCommand(ANA, NotificationType.WEATHER_WARNING, false, null));

    assertThat(preferences.read(ANA).defaults())
        .contains(new TypeSetting(NotificationType.WEATHER_WARNING, false))
        .contains(new TypeSetting(NotificationType.OFFICIAL_CHANGE, true));
  }

  @Test
  void aChoiceForOneEventHoldsOnEachConnectionAndSurvivesAnOverallChange() {
    perEvent.connect(EVENT, TICKET, SECOND_TICKET);

    preferences.change(
        new ChangeSettingCommand(ANA, NotificationType.OFFICIAL_CHANGE, true, SECOND_TICKET));
    preferences.change(
        new ChangeSettingCommand(ANA, NotificationType.OFFICIAL_CHANGE, false, null));

    SettingsOverview overview = preferences.read(ANA);
    assertThat(overview.defaults())
        .contains(new TypeSetting(NotificationType.OFFICIAL_CHANGE, false));
    assertThat(overview.overrides())
        .containsExactly(
            new EventSetting(TICKET, EVENT, NotificationType.OFFICIAL_CHANGE, true),
            new EventSetting(SECOND_TICKET, EVENT, NotificationType.OFFICIAL_CHANGE, true));
  }

  @Test
  void turningAnEventsTypeOffKeepsItOff() {
    perEvent.connect(EVENT, TICKET);

    preferences.change(
        new ChangeSettingCommand(ANA, NotificationType.OPERATIONAL_ALERT, false, TICKET));

    assertThat(preferences.read(ANA).overrides())
        .containsExactly(
            new EventSetting(TICKET, EVENT, NotificationType.OPERATIONAL_ALERT, false));
  }

  @Test
  void aConnectionThatIsNotTheParticipantsIsNotFound() {
    UUID someoneElses = UUID.randomUUID();

    assertThatThrownBy(
            () ->
                preferences.change(
                    new ChangeSettingCommand(
                        ANA, NotificationType.RECOGNITION, false, someoneElses)))
        .isInstanceOf(ConnectionNotFoundException.class)
        .hasMessageContaining(someoneElses.toString());
  }

  /** The overall port in memory: every type on until saved. */
  private static final class InMemoryOverall implements NotificationSettingsRepository {

    private final Map<UUID, Map<NotificationType, Boolean>> stored = new HashMap<>();

    @Override
    public NotificationSettings findByUser(UUID userId) {
      return NotificationSettings.restore(userId, stored.getOrDefault(userId, Map.of()));
    }

    @Override
    public void save(NotificationSettings settings) {
      stored.put(settings.getUserId(), Map.copyOf(settings.getChoices()));
    }
  }

  /** The per-event port in memory, for Ana's connections only. */
  private static final class InMemoryPerEvent implements EventNotificationSettingsRepository {

    private final Map<UUID, List<UUID>> connections = new HashMap<>();
    private final Map<UUID, Map<NotificationType, Boolean>> stored = new HashMap<>();

    void connect(UUID eventId, UUID... connectionIds) {
      connections.put(eventId, List.of(connectionIds));
    }

    @Override
    public Optional<EventNotificationSettings> findByConnection(UUID userId, UUID connectionId) {
      return findByUser(userId).stream().filter(e -> e.isReachedThrough(connectionId)).findFirst();
    }

    @Override
    public List<EventNotificationSettings> findByUser(UUID userId) {
      if (!userId.equals(ANA)) {
        return List.of();
      }
      return connections.entrySet().stream()
          .map(
              e ->
                  EventNotificationSettings.restore(
                      userId, e.getKey(), e.getValue(), stored.getOrDefault(e.getKey(), Map.of())))
          .toList();
    }

    @Override
    public void save(EventNotificationSettings settings) {
      stored.put(settings.getEventId(), Map.copyOf(settings.getChoices()));
    }
  }
}
