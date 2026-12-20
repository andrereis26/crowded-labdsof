package com.crowded.core.report.infrastructure.persistence.entity;

import com.crowded.core.report.domain.model.RecognitionImpact;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Row of {@code recognition}. */
@Entity
@Table(name = "recognition")
public class RecognitionEntity {

  @Id private UUID id;

  @Column(name = "report_id", nullable = false)
  private UUID reportId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private RecognitionImpact impact;

  @Column(name = "reached_users")
  private Integer reachedUsers;

  @Column(name = "granted_at", nullable = false)
  private Instant grantedAt;

  public UUID getId() {
    return id;
  }

  public void setId(UUID id) {
    this.id = id;
  }

  public UUID getReportId() {
    return reportId;
  }

  public void setReportId(UUID reportId) {
    this.reportId = reportId;
  }

  public RecognitionImpact getImpact() {
    return impact;
  }

  public void setImpact(RecognitionImpact impact) {
    this.impact = impact;
  }

  public Integer getReachedUsers() {
    return reachedUsers;
  }

  public void setReachedUsers(Integer reachedUsers) {
    this.reachedUsers = reachedUsers;
  }

  public Instant getGrantedAt() {
    return grantedAt;
  }

  public void setGrantedAt(Instant grantedAt) {
    this.grantedAt = grantedAt;
  }
}
