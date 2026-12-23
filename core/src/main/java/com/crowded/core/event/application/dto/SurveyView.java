package com.crowded.core.event.application.dto;

import com.crowded.core.event.domain.model.SurveyResults;
import com.crowded.core.event.domain.model.SurveyType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A survey as its reader sees it: a participant with their own answer, a member of the organization
 * with the results.
 *
 * @param closesAt null while it stays open
 * @param open whether it still takes answers
 * @param myAnswer the participant's answer; null before they answer, and for members
 * @param results the answers without who gave them; null for participants
 */
public record SurveyView(
    UUID id,
    SurveyType type,
    String text,
    List<String> options,
    boolean urgent,
    Instant publishedAt,
    Instant closesAt,
    boolean open,
    String myAnswer,
    SurveyResults results) {

  public SurveyView {
    options = List.copyOf(options);
  }
}
