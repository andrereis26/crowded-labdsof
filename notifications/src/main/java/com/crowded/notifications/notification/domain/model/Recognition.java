package com.crowded.notifications.notification.domain.model;

import java.time.Duration;
import java.util.Objects;
import java.util.UUID;

/**
 * The organization marked a participant's report as helpful, told only to that participant with
 * what the report led to. Core owns it; Notifications only reads it.
 */
public final class Recognition {

  private static final String TITLE = "O teu reporte ajudou";
  private static final String MARKED = "A organização marcou o teu reporte como útil";

  private final UUID id;
  private final UUID eventId;
  private final String impact;
  private final Integer reachedUsers;
  private final Duration resolvedAfter;

  private Recognition(
      UUID id, UUID eventId, String impact, Integer reachedUsers, Duration resolvedAfter) {
    this.id = Objects.requireNonNull(id, "id");
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.impact = Objects.requireNonNull(impact, "impact");
    this.reachedUsers = reachedUsers;
    this.resolvedAfter = resolvedAfter;
  }

  /**
   * The recognition as Core stored it.
   *
   * @param impact {@code INCIDENT_RESOLVED}, {@code ALERT_SENT} or {@code HELPFUL}
   * @param reachedUsers how many people the alerts about the report's incident reached; null for
   *     none
   * @param resolvedAfter how long after the report its incident was resolved; null when unknown
   */
  public static Recognition restore(
      UUID id, UUID eventId, String impact, Integer reachedUsers, Duration resolvedAfter) {
    return new Recognition(id, eventId, impact, reachedUsers, resolvedAfter);
  }

  /** Whether the recognized report was made at the event {@code event}. */
  public boolean isOf(UUID event) {
    return eventId.equals(event);
  }

  /** What the reporter reads: the impact Core recorded, never anything about other people. */
  public NotificationText describe() {
    boolean reached = reachedUsers != null && reachedUsers > 0;
    String body =
        switch (impact) {
          case "INCIDENT_RESOLVED" ->
              MARKED
                  + ": o problema foi resolvido"
                  + (resolvedAfter == null ? "" : " em " + minutes(resolvedAfter))
                  + "."
                  + (reached ? " Um alerta chegou a " + people(reachedUsers) + "." : "");
          case "ALERT_SENT" ->
              MARKED + " e enviou um alerta a " + people(reached ? reachedUsers : 0) + ".";
          default -> MARKED + ". Obrigado por ajudares quem está no evento contigo.";
        };
    return new NotificationText(TITLE, body);
  }

  private static String minutes(Duration duration) {
    long minutes = Math.max(1, duration.toMinutes());
    return minutes + " min";
  }

  /**
   * "1 pessoa", "1 240 pessoas": thousands apart with a no-break space, as Portuguese writes them.
   */
  private static String people(int count) {
    String digits = Integer.toString(count);
    StringBuilder grouped = new StringBuilder();
    for (int i = 0; i < digits.length(); i++) {
      if (i > 0 && (digits.length() - i) % 3 == 0) {
        grouped.append('\u00A0');
      }
      grouped.append(digits.charAt(i));
    }
    return grouped + (count == 1 ? " pessoa" : " pessoas");
  }

  public UUID getId() {
    return id;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Recognition recognition && id.equals(recognition.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "Recognition[" + id + ", " + impact + "]";
  }
}
