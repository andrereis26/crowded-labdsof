package com.crowded.jobs.report.domain.model;

/** How reports were put together, as {@code grouping_method} in the database. */
public enum GroupingMethod {
  /** The AI found them similar and wrote the summary. */
  AI_SIMILARITY,
  /** Same category and place in the same time window, or a report alone. */
  CATEGORY_TIME_WINDOW
}
