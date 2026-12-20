package com.crowded.notifications.notification.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.Formula;
import org.hibernate.annotations.Immutable;

/** Row of Core's {@code report}, read only and without its reporter or text (ADR 0002). */
@Entity
@Immutable
@Table(name = "report")
public class ReportEntity {

  @Id private UUID id;

  @Column(name = "event_id", nullable = false)
  private UUID eventId;

  @Column(name = "report_category_code", nullable = false)
  private String categoryCode;

  @Formula("(SELECT c.name FROM report_category c WHERE c.code = report_category_code)")
  private String categoryName;

  @Column(name = "reported_crowd_level", columnDefinition = "crowd_level")
  private String crowdLevel;

  @Column(name = "reported_queue_point")
  private String queuePoint;

  @Column(name = "reported_wait_minutes")
  private Integer waitMinutes;

  public UUID getId() {
    return id;
  }

  public UUID getEventId() {
    return eventId;
  }

  public String getCategoryCode() {
    return categoryCode;
  }

  public String getCategoryName() {
    return categoryName;
  }

  public String getCrowdLevel() {
    return crowdLevel;
  }

  public String getQueuePoint() {
    return queuePoint;
  }

  public Integer getWaitMinutes() {
    return waitMinutes;
  }
}
