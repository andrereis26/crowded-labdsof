package com.crowded.jobs.report.domain.repository;

import com.crowded.jobs.report.domain.model.Report;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The participants' reports, which Core owns. */
public interface ReportRepository {

  /** The report with {@code id}; empty when there is none. */
  Optional<Report> findById(UUID id);

  /**
   * The other reports of the same event made at most {@code window} before or after {@code report},
   * the newest first, without those of personal categories or in a resolved incident.
   */
  List<Report> findAround(Report report, Duration window);
}
