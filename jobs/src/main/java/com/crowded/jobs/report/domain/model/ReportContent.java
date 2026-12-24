package com.crowded.jobs.report.domain.model;

import java.util.Objects;

/**
 * What a participant reported, without who they are.
 *
 * @param category code of its category
 * @param personal whether the category is about the reporter, such as a lost item
 * @param crowdLevel how crowded they said it is; null for other categories
 * @param queuePoint the queue they mean, the only place a report names; null for other categories
 * @param waitMinutes how long they said the queue takes; null when they did not say
 * @param description their own words; null when they wrote none
 */
public record ReportContent(
    String category,
    boolean personal,
    String crowdLevel,
    String queuePoint,
    Integer waitMinutes,
    String description) {

  public ReportContent {
    Objects.requireNonNull(category, "category");
  }

  /** Whether both are of the same category and about the same place. */
  boolean sameKindAndPlaceAs(ReportContent other) {
    return category.equals(other.category) && Objects.equals(queuePoint, other.queuePoint);
  }
}
