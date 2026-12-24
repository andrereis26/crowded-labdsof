package com.crowded.core.report.infrastructure.persistence.entity;

import com.crowded.core.report.domain.model.ConfirmationAnswer;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Row of {@code confirmation}. */
@Entity
@Table(name = "confirmation")
public class ConfirmationEntity {

  @Id private UUID id;

  @Column(name = "report_id", nullable = false)
  private UUID reportId;

  /** Null once the participant's account is deleted. */
  @Column(name = "user_id")
  private UUID userId;

  @Enumerated(EnumType.STRING)
  @JdbcTypeCode(SqlTypes.NAMED_ENUM)
  @Column(columnDefinition = "confirmation_answer", nullable = false)
  private ConfirmationAnswer answer;

  @Column(name = "answered_at", nullable = false)
  private Instant answeredAt;

  @Column(name = "location_verified", nullable = false)
  private boolean locationVerified;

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

  public UUID getUserId() {
    return userId;
  }

  public void setUserId(UUID userId) {
    this.userId = userId;
  }

  public ConfirmationAnswer getAnswer() {
    return answer;
  }

  public void setAnswer(ConfirmationAnswer answer) {
    this.answer = answer;
  }

  public Instant getAnsweredAt() {
    return answeredAt;
  }

  public void setAnsweredAt(Instant answeredAt) {
    this.answeredAt = answeredAt;
  }

  public boolean isLocationVerified() {
    return locationVerified;
  }

  public void setLocationVerified(boolean locationVerified) {
    this.locationVerified = locationVerified;
  }
}
