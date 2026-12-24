package com.crowded.core.report.domain.repository;

import com.crowded.core.report.domain.model.ReportPhoto;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The photos of reports. */
public interface ReportPhotoRepository {

  /** Stores the photo of a report already stored, in the caller's transaction. */
  void add(ReportPhoto photo);

  /** The photo of the report {@code reportId}; empty when it has none. */
  Optional<ReportPhoto> findByReportId(UUID reportId);

  /** Which of {@code reportIds} have a photo, without reading the photos. */
  Set<UUID> findReportsWithPhoto(Collection<UUID> reportIds);

  /** Deletes the photos of {@code reportIds}, in the caller's transaction. */
  void removeByReports(Collection<UUID> reportIds);
}
