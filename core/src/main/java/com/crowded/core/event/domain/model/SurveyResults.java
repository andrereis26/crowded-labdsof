package com.crowded.core.event.domain.model;

import java.util.List;

/**
 * What the organization sees of a survey's answers, without who gave them.
 *
 * @param responses how many participants answered
 * @param counts how many chose each option, in the options' order; empty for ideas
 * @param ideas the ideas written, the newest first; empty for a survey with options
 */
public record SurveyResults(int responses, List<Integer> counts, List<String> ideas) {

  public SurveyResults {
    counts = List.copyOf(counts);
    ideas = List.copyOf(ideas);
  }
}
