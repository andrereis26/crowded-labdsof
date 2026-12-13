package com.crowded.core.outbox.application.service;

import com.crowded.core.outbox.domain.model.ReportSubmitted;
import com.crowded.core.outbox.domain.repository.OutboxRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Announces a new report through the outbox, in the caller's transaction. */
@Service
public class ReportAnnouncer {

  private final OutboxRepository outbox;

  ReportAnnouncer(OutboxRepository outbox) {
    this.outbox = outbox;
  }

  /** Announces that the report {@code reportId} was submitted at {@code eventId}. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void submitted(UUID eventId, UUID reportId) {
    outbox.add(new ReportSubmitted(UUID.randomUUID(), eventId, reportId));
  }
}
