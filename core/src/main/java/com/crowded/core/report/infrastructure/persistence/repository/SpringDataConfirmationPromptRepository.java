package com.crowded.core.report.infrastructure.persistence.repository;

import com.crowded.core.report.infrastructure.persistence.entity.ConfirmationPromptEntity;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.NativeQuery;

interface SpringDataConfirmationPromptRepository
    extends JpaRepository<ConfirmationPromptEntity, ConfirmationPromptEntity.Key> {

  boolean existsByReportIdAndUserId(UUID reportId, UUID userId);

  /**
   * The participants who may be asked, as {@link
   * com.crowded.core.report.domain.repository.ConfirmationPromptRepository#pickCandidates}. Their
   * choice of confirmation prompts follows Notifications' rule: a choice for the event on any of
   * their connections, else their overall choice, else on.
   */
  @NativeQuery(
      """
      SELECT c.user_id FROM event_connection c
      JOIN app_user u ON u.id = c.user_id
      WHERE c.event_id = :eventId
        AND c.user_id IS DISTINCT FROM CAST(:reporterId AS uuid)
        AND u.role = 'PARTICIPANT' AND u.active AND u.location_consent_granted
        AND NOT EXISTS (
          SELECT 1 FROM confirmation_prompt p
          WHERE p.report_id = :reportId AND p.user_id = c.user_id)
        AND COALESCE(
          (SELECT bool_or(s.enabled) FROM event_notification_setting s
           JOIN event_connection o ON o.id = s.event_connection_id
           WHERE o.user_id = c.user_id AND o.event_id = c.event_id
             AND s.type = 'CONFIRMATION_REQUEST'),
          (SELECT g.enabled FROM user_notification_setting g
           WHERE g.user_id = c.user_id AND g.type = 'CONFIRMATION_REQUEST'),
          true)
      GROUP BY c.user_id
      HAVING max(c.last_prompted_at) IS NULL OR max(c.last_prompted_at) < :notPromptedSince
      ORDER BY random()
      LIMIT :limit
      """)
  List<UUID> pickCandidates(
      UUID eventId, UUID reportId, UUID reporterId, Instant notPromptedSince, int limit);
}
