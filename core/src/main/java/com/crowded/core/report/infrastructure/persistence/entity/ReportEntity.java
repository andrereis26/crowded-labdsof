package com.crowded.core.report.infrastructure.persistence.entity;

import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.report.domain.model.ConfidenceLevel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Row of {@code report}. An update writes only the columns that changed: an answer changes the
 * confidence while the grouping sets the incident, and neither may undo the other.
 */
@Entity
@DynamicUpdate
@Table(name = "report")
public class ReportEntity {

  @Id private UUID id;

  @Column(name = "event_id", nullable = false)
  private UUID eventId;

  /** Null once the reporter's account is deleted. */
  @Column(name = "user_id")
  private UUID reporterId;

  @Column(name = "report_category_code", nullable = false)
  private String categoryCode;

  private String description;

  @Enumerated(EnumType.STRING)
  @JdbcTypeCode(SqlTypes.NAMED_ENUM)
  @Column(name = "reported_crowd_level")
  private CrowdLevel reportedCrowdLevel;

  @Column(name = "reported_queue_point")
  private String reportedQueuePoint;

  @Column(name = "reported_wait_minutes")
  private Integer reportedWaitMinutes;

  @Column(name = "reported_at", nullable = false)
  private Instant reportedAt;

  @Column(name = "location_verified", nullable = false)
  private boolean locationVerified;

  @Column(name = "confidence_score", nullable = false)
  private double confidenceScore;

  @Enumerated(EnumType.STRING)
  @JdbcTypeCode(SqlTypes.NAMED_ENUM)
  @Column(name = "confidence_level", nullable = false)
  private ConfidenceLevel confidenceLevel;

  @Column(name = "confidence_computed_at", nullable = false)
  private Instant confidenceComputedAt;

  @Column(name = "incident_id")
  private UUID incidentId;

  public UUID getId() {
    return id;
  }

  public void setId(UUID id) {
    this.id = id;
  }

  public UUID getEventId() {
    return eventId;
  }

  public void setEventId(UUID eventId) {
    this.eventId = eventId;
  }

  public UUID getReporterId() {
    return reporterId;
  }

  public void setReporterId(UUID reporterId) {
    this.reporterId = reporterId;
  }

  public String getCategoryCode() {
    return categoryCode;
  }

  public void setCategoryCode(String categoryCode) {
    this.categoryCode = categoryCode;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public CrowdLevel getReportedCrowdLevel() {
    return reportedCrowdLevel;
  }

  public void setReportedCrowdLevel(CrowdLevel reportedCrowdLevel) {
    this.reportedCrowdLevel = reportedCrowdLevel;
  }

  public String getReportedQueuePoint() {
    return reportedQueuePoint;
  }

  public void setReportedQueuePoint(String reportedQueuePoint) {
    this.reportedQueuePoint = reportedQueuePoint;
  }

  public Integer getReportedWaitMinutes() {
    return reportedWaitMinutes;
  }

  public void setReportedWaitMinutes(Integer reportedWaitMinutes) {
    this.reportedWaitMinutes = reportedWaitMinutes;
  }

  public Instant getReportedAt() {
    return reportedAt;
  }

  public void setReportedAt(Instant reportedAt) {
    this.reportedAt = reportedAt;
  }

  public boolean isLocationVerified() {
    return locationVerified;
  }

  public void setLocationVerified(boolean locationVerified) {
    this.locationVerified = locationVerified;
  }

  public double getConfidenceScore() {
    return confidenceScore;
  }

  public void setConfidenceScore(double confidenceScore) {
    this.confidenceScore = confidenceScore;
  }

  public ConfidenceLevel getConfidenceLevel() {
    return confidenceLevel;
  }

  public void setConfidenceLevel(ConfidenceLevel confidenceLevel) {
    this.confidenceLevel = confidenceLevel;
  }

  public Instant getConfidenceComputedAt() {
    return confidenceComputedAt;
  }

  public void setConfidenceComputedAt(Instant confidenceComputedAt) {
    this.confidenceComputedAt = confidenceComputedAt;
  }

  public UUID getIncidentId() {
    return incidentId;
  }

  public void setIncidentId(UUID incidentId) {
    this.incidentId = incidentId;
  }
}
