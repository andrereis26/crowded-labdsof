package com.crowded.notifications.notification.domain.model;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * A participant's report that Core asked some participants to confirm. They read what was reported,
 * never who reported it or what they wrote. Notifications only reads it: Core owns it.
 */
public final class ReportToConfirm {

  private static final Map<String, String> CROWD =
      Map.of(
          "LOW", "Pouca gente",
          "MODERATE", "Lotação moderada",
          "HIGH", "Muita gente",
          "FULL", "Recinto lotado");

  private final UUID id;
  private final UUID eventId;
  private final String categoryCode;
  private final String categoryName;
  private final String crowdLevel;
  private final String queuePoint;
  private final Integer waitMinutes;

  private ReportToConfirm(
      UUID id,
      UUID eventId,
      String categoryCode,
      String categoryName,
      String crowdLevel,
      String queuePoint,
      Integer waitMinutes) {
    this.id = Objects.requireNonNull(id, "id");
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.categoryCode = Objects.requireNonNull(categoryCode, "categoryCode");
    this.categoryName = Objects.requireNonNull(categoryName, "categoryName");
    this.crowdLevel = crowdLevel;
    this.queuePoint = queuePoint;
    this.waitMinutes = waitMinutes;
  }

  /**
   * The report as Core stored it.
   *
   * @param categoryName the category's name, as participants read it
   * @param crowdLevel the reported crowd level, for a crowd report; else null
   * @param queuePoint the queue point, for a queue report; else null
   * @param waitMinutes the reported wait, or null
   */
  public static ReportToConfirm restore(
      UUID id,
      UUID eventId,
      String categoryCode,
      String categoryName,
      String crowdLevel,
      String queuePoint,
      Integer waitMinutes) {
    return new ReportToConfirm(
        id, eventId, categoryCode, categoryName, crowdLevel, queuePoint, waitMinutes);
  }

  /** Whether this report is about the event {@code event}. */
  public boolean isOf(UUID event) {
    return eventId.equals(event);
  }

  /** "Confirmas isto?" with what was reported, such as "Fila · Porta C · cerca de 30 min". */
  public NotificationText describe() {
    return new NotificationText("Confirmas isto?", subject() + ". Responde Sim ou Não.");
  }

  private String subject() {
    if (crowdLevel != null && CROWD.containsKey(crowdLevel)) {
      return CROWD.get(crowdLevel);
    }
    if ("QUEUE_LENGTH".equals(categoryCode) && queuePoint != null) {
      return "Fila · "
          + queuePoint
          + (waitMinutes == null ? "" : " · cerca de " + waitMinutes + " min");
    }
    return categoryName;
  }

  public UUID getId() {
    return id;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof ReportToConfirm report && id.equals(report.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "ReportToConfirm[" + id + ", " + categoryCode + "]";
  }
}
