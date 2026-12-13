package com.crowded.core.report.domain.repository;

import com.crowded.core.report.domain.model.Report;
import java.util.Optional;
import java.util.UUID;

/** The participants' reports. */
public interface ReportRepository {

  /** Stores a new report, in the caller's transaction. */
  void add(Report report);

  /** The report with {@code id}; empty when there is none. */
  Optional<Report> findById(UUID id);
}
