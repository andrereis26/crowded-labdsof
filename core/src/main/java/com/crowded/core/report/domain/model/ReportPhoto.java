package com.crowded.core.report.domain.model;

import com.crowded.core.shared.domain.model.Image;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The photo of a report, at most one: an aggregate of its own, so a report does not carry its
 * bytes. Its identity is the report's.
 */
public final class ReportPhoto {

  private final UUID reportId;
  private final Image image;
  private final Instant storedAt;

  private ReportPhoto(UUID reportId, Image image, Instant storedAt) {
    this.reportId = Objects.requireNonNull(reportId, "reportId");
    this.image = Objects.requireNonNull(image, "image");
    this.storedAt = Objects.requireNonNull(storedAt, "storedAt");
  }

  /**
   * The photo sent with the report, without its metadata.
   *
   * @throws com.crowded.core.shared.domain.exception.RuleViolationException when the file is not an
   *     accepted image ({@link Image#uploaded})
   */
  public static ReportPhoto attach(Report report, byte[] file) {
    return new ReportPhoto(report.getId(), Image.uploaded(file), report.getReportedAt());
  }

  /** A stored photo, as it was saved. */
  public static ReportPhoto restore(UUID reportId, Image image, Instant storedAt) {
    return new ReportPhoto(reportId, image, storedAt);
  }

  public UUID getReportId() {
    return reportId;
  }

  public Image getImage() {
    return image;
  }

  public Instant getStoredAt() {
    return storedAt;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof ReportPhoto photo && reportId.equals(photo.reportId);
  }

  @Override
  public int hashCode() {
    return reportId.hashCode();
  }
}
