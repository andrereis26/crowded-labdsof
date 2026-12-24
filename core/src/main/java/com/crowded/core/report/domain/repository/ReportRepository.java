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

  /**
   * The report, locked until the caller's transaction ends, so answers that arrive together are
   * counted one after the other; empty when there is none.
   */
  Optional<Report> lockById(UUID id);

  /** Stores the confidence the report has now, in the caller's transaction. */
  void updateConfidence(Report report);

  /**
   * Stores that the report no longer has a reporter ({@link Report#anonymize}), in the caller's
   * transaction.
   */
  void updateAnonymized(Report report);

  /**
   * The reports whose confidence is Medium or High, locked until the caller's transaction ends;
   * those another transaction holds are left out. They are the only ones whose level can still
   * fall.
   */
  List<Report> lockConfident();

  /**
   * The reports among {@code ids} that are in no incident, the oldest first, locked until the
   * caller's transaction ends, so a report is grouped only once; empty for none.
   */
  List<Report> lockUngrouped(Collection<UUID> ids);

  /** Stores the incident the report is in now, in the caller's transaction. */
  void updateIncident(Report report);

  /** The reports among {@code ids}, in no order; empty for none. */
  List<Report> findAllById(Collection<UUID> ids);

  /** The reports {@code reporterId} sent, the newest first; empty when there are none. */
  List<Report> findByReporter(UUID reporterId);

  /** The reports grouped into any of {@code incidentIds}, the oldest first; empty for none. */
  List<Report> findByIncidents(Collection<UUID> incidentIds);
}
