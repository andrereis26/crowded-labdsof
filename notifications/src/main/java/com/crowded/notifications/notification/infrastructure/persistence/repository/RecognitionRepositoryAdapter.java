package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.domain.model.Recognition;
import com.crowded.notifications.notification.domain.repository.RecognitionRepository;
import com.crowded.notifications.notification.infrastructure.persistence.mapper.RecognitionPersistenceMapper;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** {@link RecognitionRepository} on Core's {@code recognition} in PostgreSQL. */
@Repository
class RecognitionRepositoryAdapter implements RecognitionRepository {

  private final SpringDataRecognitionRepository recognitions;
  private final RecognitionPersistenceMapper mapper;

  RecognitionRepositoryAdapter(
      SpringDataRecognitionRepository recognitions, RecognitionPersistenceMapper mapper) {
    this.recognitions = recognitions;
    this.mapper = mapper;
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<Recognition> findById(UUID recognitionId) {
    return recognitions.findRecognitionById(recognitionId).map(mapper::toDomain);
  }
}
