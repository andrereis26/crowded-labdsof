package com.crowded.core.event.api.dto;

import com.crowded.core.event.domain.model.SurveyType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A survey of {@code GET /events/{eventId}/surveys}, also the response of publishing one.
 *
 * @param closesAt null while it stays open
 * @param open whether it still takes answers
 * @param myAnswer the participant's answer; null before they answer, and for members
 * @param results the answers, for members of the organization; null for participants
 */
public record EventSurveyResponse(
    UUID id,
    SurveyType type,
    String text,
    List<String> options,
    boolean urgent,
    Instant publishedAt,
    Instant closesAt,
    boolean open,
    String myAnswer,
    SurveyResultsResponse results) {

  public EventSurveyResponse {
    options = List.copyOf(options);
  }
}
