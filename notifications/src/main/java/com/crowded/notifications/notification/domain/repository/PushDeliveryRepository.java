package com.crowded.notifications.notification.domain.repository;

import com.crowded.notifications.notification.domain.model.PushDelivery;
import java.time.Instant;
import java.util.List;

/** The pushes to send and what became of them. */
public interface PushDeliveryRepository {

  /** Stores new pushes. */
  void addAll(List<PushDelivery> deliveries);

  /**
   * Up to {@code limit} pushes due at {@code now}, oldest first, locked until the caller's
   * transaction ends so that another instance skips them. Needs a transaction.
   */
  List<PushDelivery> lockDue(Instant now, int limit);

  /**
   * Stores the status, attempts and next attempt of {@code delivery}; nothing when it was removed
   * with its device meanwhile.
   */
  void save(PushDelivery delivery);
}
