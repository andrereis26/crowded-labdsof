package com.crowded.notifications.notification.infrastructure.persistence.entity;

import com.crowded.notifications.notification.domain.model.NotificationType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Row of {@code user_notification_setting}: a participant's overall choice for one type. Written
 * with an upsert.
 */
@Entity
@Table(name = "user_notification_setting")
public class UserNotificationSettingEntity {

  @Id private UUID id;

  @Column(name = "user_id", nullable = false)
  private UUID userId;

  @Enumerated(EnumType.STRING)
  @JdbcTypeCode(SqlTypes.NAMED_ENUM)
  @Column(columnDefinition = "notification_type", nullable = false)
  private NotificationType type;

  @Column(nullable = false)
  private boolean enabled;

  public UUID getId() {
    return id;
  }

  public NotificationType getType() {
    return type;
  }

  public boolean isEnabled() {
    return enabled;
  }
}
