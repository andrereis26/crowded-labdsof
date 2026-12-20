package com.crowded.core.report.infrastructure.persistence.repository;

import com.crowded.core.report.domain.repository.ConfirmationPromptRepository;
import com.crowded.core.report.infrastructure.persistence.entity.ConfirmationPromptEntity;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Repository;

/** {@link ConfirmationPromptRepository} on PostgreSQL. */
@Repository
class ConfirmationPromptRepositoryAdapter implements ConfirmationPromptRepository {

  private final SpringDataConfirmationPromptRepository prompts;

  ConfirmationPromptRepositoryAdapter(SpringDataConfirmationPromptRepository prompts) {
    this.prompts = prompts;
  }

  @Override
  public boolean wasAsked(UUID reportId, UUID userId) {
    return prompts.existsByReportIdAndUserId(reportId, userId);
  }

  @Override
  public List<UUID> pickCandidates(
      UUID eventId, UUID reportId, UUID reporterId, Instant notPromptedSince, int limit) {
    return prompts.pickCandidates(eventId, reportId, reporterId, notPromptedSince, limit);
  }

  @Override
  public void addAll(UUID reportId, Collection<UUID> userIds, Instant at) {
    prompts.saveAll(
        userIds.stream()
            .map(
                userId -> {
                  ConfirmationPromptEntity prompt = new ConfirmationPromptEntity();
                  prompt.setReportId(reportId);
                  prompt.setUserId(userId);
                  prompt.setPromptedAt(at);
                  return prompt;
                })
            .toList());
  }
}
