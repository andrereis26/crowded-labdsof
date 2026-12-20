package com.crowded.core.report.domain.repository;

import com.crowded.core.report.domain.model.Confirmation;
import com.crowded.core.report.domain.model.ConfirmationAnswer;
import com.crowded.core.report.domain.model.ConfirmationTally;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The participants' answers about reports. */
public interface ConfirmationRepository {

  /**
   * Stores a new answer, in the caller's transaction.
   *
   * @throws com.crowded.core.shared.domain.exception.ConflictException when the participant already
   *     answered about the report
   */
  void add(Confirmation confirmation);

  /** The answer of {@code userId} about {@code reportId}; empty when they did not answer. */
  Optional<ConfirmationAnswer> findAnswer(UUID reportId, UUID userId);

  /** How many "Yes" and "No" answers {@code reportId} has, and when the latest came. */
  ConfirmationTally tally(UUID reportId);

  /** The answers {@code userId} gave, the newest first; empty when there are none. */
  List<Confirmation> findByUser(UUID userId);

  /**
   * How many participants answered yes about each of {@code reportIds}; a report nobody confirmed
   * is left out.
   */
  Map<UUID, Integer> countYesByReports(Collection<UUID> reportIds);

  /** How many participants answered about {@code reportId}. */
  int countByReport(UUID reportId);
}
