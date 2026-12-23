package com.crowded.notifications.notification.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * An urgent survey an organization published on its event's page through Core. Every participant
 * reads the same text: that the organization asks, and its question. Core owns it; Notifications
 * only reads it.
 */
public final class OrganizationSurvey {

  private final UUID id;
  private final UUID eventId;
  private final String text;

  private OrganizationSurvey(UUID id, UUID eventId, String text) {
    this.id = Objects.requireNonNull(id, "id");
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.text = Objects.requireNonNull(text, "text");
  }

  /** The survey as Core stored it. */
  public static OrganizationSurvey restore(UUID id, UUID eventId, String text) {
    return new OrganizationSurvey(id, eventId, text);
  }

  /** Whether this survey is about the event {@code event}. */
  public boolean isOf(UUID event) {
    return eventId.equals(event);
  }

  /** What the notification of this survey tells every participant. */
  public NotificationText describe() {
    return new NotificationText("Pedido urgente da organização", text.strip());
  }

  public UUID getId() {
    return id;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof OrganizationSurvey survey && id.equals(survey.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "OrganizationSurvey[" + id + "]";
  }
}
