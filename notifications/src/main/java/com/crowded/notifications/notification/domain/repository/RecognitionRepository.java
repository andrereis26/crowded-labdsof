package com.crowded.notifications.notification.domain.repository;

import com.crowded.notifications.notification.domain.model.Recognition;
import java.util.Optional;
import java.util.UUID;

/** The recognitions Core records. */
public interface RecognitionRepository {

  /** The recognition {@code recognitionId}, or empty when it does not exist. */
  Optional<Recognition> findById(UUID recognitionId);
}
