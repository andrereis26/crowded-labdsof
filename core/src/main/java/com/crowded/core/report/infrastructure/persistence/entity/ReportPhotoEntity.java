package com.crowded.core.report.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Row of {@code report_photo}: a report's photo and its media type. */
@Entity
@Table(name = "report_photo")
public class ReportPhotoEntity {

  @Id
  @Column(name = "report_id")
  private UUID reportId;

  @Column(name = "media_type", nullable = false)
  private String mediaType;

  @Column(nullable = false)
  private byte[] content;

  @Column(name = "stored_at", nullable = false)
  private Instant storedAt;

  public UUID getReportId() {
    return reportId;
  }

  public void setReportId(UUID reportId) {
    this.reportId = reportId;
  }

  public String getMediaType() {
    return mediaType;
  }

  public void setMediaType(String mediaType) {
    this.mediaType = mediaType;
  }

  public byte[] getContent() {
    return content == null ? null : content.clone();
  }

  public void setContent(byte[] content) {
    this.content = content == null ? null : content.clone();
  }

  public Instant getStoredAt() {
    return storedAt;
  }

  public void setStoredAt(Instant storedAt) {
    this.storedAt = storedAt;
  }
}
