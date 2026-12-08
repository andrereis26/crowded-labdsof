package com.crowded.notifications.notification.infrastructure.persistence.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.crowded.notifications.notification.domain.model.EventNotificationSettings;
import com.crowded.notifications.notification.domain.model.NotificationType;
import com.crowded.notifications.notification.infrastructure.persistence.repository.EventSettingRow;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NotificationSettingsPersistenceMapperTest {

  private static final UUID ANA = UUID.randomUUID();
  private static final UUID EVENT = UUID.randomUUID();
  private static final UUID OTHER_EVENT = UUID.randomUUID();
  private static final UUID TICKET = UUID.randomUUID();
  private static final UUID SECOND_TICKET = UUID.randomUUID();
  private static final UUID ACCESS_CODE = UUID.randomUUID();

  private final NotificationSettingsPersistenceMapper mapper =
      new NotificationSettingsPersistenceMapperImpl();

  @Test
  void groupsTheConnectionsByEventAndCountsDisagreeingOnesAsOn() {
    List<EventNotificationSettings> events =
        mapper.toEventSettings(
            ANA,
            List.of(
                row(TICKET, EVENT, "OFFICIAL_CHANGE", false),
                row(ACCESS_CODE, OTHER_EVENT, null, null),
                row(SECOND_TICKET, EVENT, "OFFICIAL_CHANGE", true)));

    assertThat(events).hasSize(2);
    EventNotificationSettings first = events.getFirst();
    assertThat(first.getEventId()).isEqualTo(EVENT);
    assertThat(first.getConnectionIds()).containsExactly(TICKET, SECOND_TICKET);
    assertThat(first.choiceFor(NotificationType.OFFICIAL_CHANGE)).contains(true);
    assertThat(events.get(1).getChoices()).isEmpty();
  }

  private static EventSettingRow row(UUID connection, UUID event, String type, Boolean enabled) {
    return new EventSettingRow() {
      @Override
      public UUID getConnectionId() {
        return connection;
      }

      @Override
      public UUID getEventId() {
        return event;
      }

      @Override
      public String getType() {
        return type;
      }

      @Override
      public Boolean getEnabled() {
        return enabled;
      }
    };
  }
}
