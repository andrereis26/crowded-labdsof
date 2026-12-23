package com.crowded.core.event.application.dto;

import com.crowded.core.event.domain.model.SurveyType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Publish a survey on the event's page, on behalf of {@code userId}.
 *
 * @param userId the signed-in user, from the token's subject
 * @param options what participants choose from; empty for a call for ideas
 * @param closesAt when it stops taking answers; null to keep it open
 */
public record PublishSurveyCommand(
    UUID eventId,
    UUID userId,
    SurveyType type,
    String text,
    List<String> options,
    boolean urgent,
    Instant closesAt) {

  public PublishSurveyCommand {
    options = options == null ? List.of() : List.copyOf(options);
  }
}
