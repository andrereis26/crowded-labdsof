package com.crowded.core.report.domain.repository;

import com.crowded.core.report.domain.model.Report;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The participants' reports. */
public interface ReportRepository {

  /** Stores a new report, in the caller's transaction. */
  void add(Report report);

  /** The report with {@code id}; empty when there is none. */
  Optional<Report> findById(UUID id);

  /**
   * The reports made from {@code since}, oldest first, locked until the caller's transaction ends;
   * those another transaction holds are left out, so two replicas never handle the same report.
   */
  List<Report> lockReportedSince(Instant since);

  /** The reports grouped into any of {@code incidentIds}, the oldest first; empty for none. */
  List<Report> findByIncidents(Collection<UUID> incidentIds);
}
