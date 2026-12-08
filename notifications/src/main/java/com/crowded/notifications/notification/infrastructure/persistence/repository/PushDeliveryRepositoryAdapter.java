package com.crowded.notifications.notification.infrastructure.persistence.repository;

import com.crowded.notifications.notification.domain.model.PushDelivery;
import com.crowded.notifications.notification.domain.repository.PushDeliveryRepository;
import com.crowded.notifications.notification.infrastructure.persistence.mapper.PushPersistenceMapper;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link PushDeliveryRepository} on PostgreSQL. */
@Repository
class PushDeliveryRepositoryAdapter implements PushDeliveryRepository {

  private final SpringDataPushDeliveryRepository deliveries;
  private final PushPersistenceMapper mapper;

  PushDeliveryRepositoryAdapter(
      SpringDataPushDeliveryRepository deliveries, PushPersistenceMapper mapper) {
    this.deliveries = deliveries;
    this.mapper = mapper;
  }

  @Override
  @Transactional
  public void addAll(List<PushDelivery> added) {
    added.forEach(delivery -> deliveries.save(mapper.toEntity(delivery)));
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public List<PushDelivery> lockDue(Instant now, int limit) {
    return deliveries.lockDue(now, limit).stream().map(mapper::toDomain).toList();
  }

  @Override
  @Transactional
  public void save(PushDelivery delivery) {
    deliveries.update(mapper.toEntity(delivery));
  }
}
