package com.crowded.jobs.report.domain.repository;

import com.crowded.jobs.report.domain.model.Report;
import com.crowded.jobs.report.domain.model.ReportGroup;
import com.crowded.jobs.report.domain.model.SimilarReports;
import java.util.List;
import java.util.Optional;

/** The AI that says which reports describe the same problem. */
public interface SimilarReportFinder {

  /**
   * Which of {@code candidates} is about the same problem as {@code report}; empty when none is, or
   * the AI is not sure.
   *
   * @throws com.crowded.jobs.report.domain.exception.AiUnavailableException when the AI does not
   *     answer
   * @throws com.crowded.jobs.report.domain.exception.InvalidAiAnswerException when it answers
   *     outside the schema
   */
  Optional<SimilarReports> find(Report report, List<ReportGroup> candidates);
}
