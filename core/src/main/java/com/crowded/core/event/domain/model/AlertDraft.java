package com.crowded.core.event.domain.model;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * An alert message the AI wrote from a member's brief and the event's facts. It is only a proposal:
 * nothing is sent or stored until the member reviews it and sends it as an alert.
 *
 * @param message stripped, never blank, at most {@value AlertMessage#MAX_LENGTH} characters
 * @param facts what the AI was given, shown next to the draft
 */
public record AlertDraft(String message, AlertFacts facts) {

  public AlertDraft {
    message = new AlertMessage(message).text();
    Objects.requireNonNull(facts, "facts");
  }

  /**
   * The draft in the AI's answer, or empty when the answer does not follow the fixed schema: only a
   * "message" that is a valid alert message. The answer is untrusted, so anything else is discarded
   * whole and cannot make Core do anything.
   */
  public static Optional<AlertDraft> fromProviderFields(Map<String, ?> fields, AlertFacts facts) {
    if (fields == null
        || !fields.keySet().equals(Set.of("message"))
        || !(fields.get("message") instanceof String text)
        || text.isBlank()
        || text.strip().length() > AlertMessage.MAX_LENGTH) {
      return Optional.empty();
    }
    return Optional.of(new AlertDraft(text, facts));
  }
}
