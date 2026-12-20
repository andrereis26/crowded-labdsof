package com.crowded.notifications.notification.domain.repository;

import com.crowded.notifications.notification.domain.model.ReportToConfirm;
import java.util.Optional;
import java.util.UUID;

/** The reports Core asks participants to confirm. */
public interface ReportToConfirmRepository {

  /** The report {@code reportId}, or empty when it does not exist. */
  Optional<ReportToConfirm> findById(UUID reportId);
}
