package com.crowded.notifications.notification.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * An incident the organization acknowledged or resolved, told to the participants who reported it.
 * The text never repeats the incident's summary, which other participants' reports wrote. Core owns
 * it; Notifications only reads it.
 */
public final class Incident {

  private final UUID id;
  private final UUID eventId;
  private final boolean resolved;

  private Incident(UUID id, UUID eventId, boolean resolved) {
    this.id = Objects.requireNonNull(id, "id");
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.resolved = resolved;
  }

  /** The incident as Core stored it. */
  public static Incident restore(UUID id, UUID eventId, boolean resolved) {
    return new Incident(id, eventId, resolved);
  }

  /** Whether this incident is about the event {@code event}. */
  public boolean isOf(UUID event) {
    return eventId.equals(event);
  }

  /** What the reporters read, from the status the incident has when the notification is written. */
  public NotificationText describe() {
    // ponytail: an incident acknowledged and resolved within seconds may say "resolvido" twice;
    // put the status in NotificationRequested if that matters.
    return resolved
        ? new NotificationText(
            "Reporte resolvido",
            "A organização resolveu a situação que reportaste. Obrigado por ajudares.")
        : new NotificationText(
            "Reporte em análise", "A organização viu o que reportaste e está a tratar do assunto.");
  }

  public UUID getId() {
    return id;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Incident incident && id.equals(incident.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "Incident[" + id + ", resolved=" + resolved + "]";
  }
}
