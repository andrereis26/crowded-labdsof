package com.crowded.core.report.domain.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Who was asked to confirm each report, and who may be asked next. */
public interface ConfirmationPromptRepository {

  /** Whether {@code userId} was asked to confirm {@code reportId}. */
  boolean wasAsked(UUID reportId, UUID userId);

  /**
   * At most {@code limit} participants, in random order, who may be asked to confirm {@code
   * reportId} at {@code eventId}: connected to it, active, with location consent, wanting
   * confirmation prompts for the event, not its reporter, not asked about it before and not asked
   * about anything at the event after {@code notPromptedSince}. {@code reporterId} is null once the
   * reporter's account is deleted.
   */
  List<UUID> pickCandidates(
      UUID eventId, UUID reportId, UUID reporterId, Instant notPromptedSince, int limit);

  /** Records that {@code userIds} were asked to confirm {@code reportId} at {@code at}. */
  void addAll(UUID reportId, Collection<UUID> userIds, Instant at);
}
