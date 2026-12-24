package com.crowded.core.report.domain.repository;

import com.crowded.core.report.domain.model.Recognition;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** The reports the organizations marked as helpful. */
public interface RecognitionRepository {

  /**
   * Stores a new recognition, in the caller's transaction.
   *
   * @throws com.crowded.core.shared.domain.exception.ConflictException when the report already has
   *     one
   */
  void add(Recognition recognition);

  /** Whether {@code reportId} was marked as helpful. */
  boolean existsForReport(UUID reportId);

  /** The recognitions of any of {@code reportIds}; empty for none. */
  List<Recognition> findByReports(Collection<UUID> reportIds);

  /** Deletes the recognitions of {@code reportIds}, in the caller's transaction. */
  void removeByReports(Collection<UUID> reportIds);
}
