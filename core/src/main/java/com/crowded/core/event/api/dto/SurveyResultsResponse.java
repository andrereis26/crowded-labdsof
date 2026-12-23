package com.crowded.core.event.api.dto;

import java.util.List;

/**
 * A survey's answers as its organization sees them, without who gave them.
 *
 * @param responses how many participants answered
 * @param counts how many chose each option, in the options' order; empty for ideas
 * @param ideas the ideas written, the newest first; empty for a survey with options
 */
public record SurveyResultsResponse(int responses, List<Integer> counts, List<String> ideas) {

  public SurveyResultsResponse {
    counts = List.copyOf(counts);
    ideas = List.copyOf(ideas);
  }
}
