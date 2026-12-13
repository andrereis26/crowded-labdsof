package com.crowded.core.outbox.domain.model;

import java.util.UUID;

/**
 * Says a participant reported something, so Jobs can group similar reports (API Outline, Messages).
 * It carries ids only.
 *
 * @param messageId id of the message, the same on every redelivery
 */
public record ReportSubmitted(UUID messageId, UUID eventId, UUID reportId) {

  /** Routing key on the {@code crowded.events} exchange. */
  public static final String ROUTING_KEY = "report.submitted";
}
