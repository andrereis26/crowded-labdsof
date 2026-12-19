package com.crowded.core.event.domain.repository;

import com.crowded.core.event.domain.model.AlertFacts;

/**
 * The AI provider that writes an alert draft (ADR 0025). It only answers with text: its answer is
 * untrusted, and any exception means it is unavailable.
 */
public interface AlertDrafter {

  /** The provider's raw answer for the member's brief and the event's facts. */
  String draft(String brief, AlertFacts facts);
}
