package com.crowded.core.report.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/** Row of {@code confirmation_prompt}: one participant asked to confirm one report. */
@Entity
@Table(name = "confirmation_prompt")
@IdClass(ConfirmationPromptEntity.Key.class)
public class ConfirmationPromptEntity {

  @Id
  @Column(name = "report_id")
  private UUID reportId;

  @Id
  @Column(name = "user_id")
  private UUID userId;

  @Column(name = "prompted_at", nullable = false)
  private Instant promptedAt;

  /** The primary key, a report and a participant. */
  public record Key(UUID reportId, UUID userId) implements Serializable {}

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

  public Instant getPromptedAt() {
    return promptedAt;
  }

  public void setPromptedAt(Instant promptedAt) {
    this.promptedAt = promptedAt;
  }
}
