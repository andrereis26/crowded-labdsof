package com.crowded.core.report.domain.model;

/** How an incident's reports were put together, as {@code grouping_method} in the database. */
public enum GroupingMethod {
  /** The AI found them similar and wrote the summary. */
  AI_SIMILARITY,
  /** Same category in the same time window, when the AI was unavailable. */
  CATEGORY_TIME_WINDOW,
  /** A member split them out of another incident. */
  MANUAL_SPLIT
}
