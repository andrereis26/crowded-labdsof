package com.crowded.jobs.report.domain.repository;

import com.crowded.jobs.report.domain.model.ReportsGrouped;

/** Where grouped reports go, for Core to make incidents of them. */
public interface GroupingResults {

  /** Publishes the message and returns once the broker confirmed it, or fails. */
  void publish(ReportsGrouped message);
}
