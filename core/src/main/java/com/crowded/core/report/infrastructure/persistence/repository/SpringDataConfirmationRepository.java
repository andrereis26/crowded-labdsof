package com.crowded.core.report.infrastructure.persistence.repository;

import com.crowded.core.report.domain.model.ConfirmationAnswer;
import com.crowded.core.report.infrastructure.persistence.entity.ConfirmationEntity;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface SpringDataConfirmationRepository extends JpaRepository<ConfirmationEntity, UUID> {

  @Query(
      "select c.answer from ConfirmationEntity c"
          + " where c.reportId = :reportId and c.userId = :userId")
  Optional<ConfirmationAnswer> findAnswer(UUID reportId, UUID userId);

  @Query(
      "select count(c) from ConfirmationEntity c"
          + " where c.reportId = :reportId and c.answer = :answer")
  int countAnswers(UUID reportId, ConfirmationAnswer answer);

  @Query("select max(c.answeredAt) from ConfirmationEntity c where c.reportId = :reportId")
  Instant lastAnsweredAt(UUID reportId);

  int countByReportId(UUID reportId);

  List<ConfirmationEntity> findByUserIdOrderByAnsweredAtDesc(UUID userId);

  /** Each report among {@code reportIds} with its yes answers, as {@code [reportId, count]}. */
  @Query(
      "select c.reportId, count(c) from ConfirmationEntity c"
          + " where c.reportId in :reportIds and c.answer = :answer group by c.reportId")
  List<Object[]> countByReportIdsAndAnswer(Collection<UUID> reportIds, ConfirmationAnswer answer);
}
