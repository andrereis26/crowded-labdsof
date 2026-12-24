package com.crowded.jobs.report.application.service;

import com.crowded.jobs.report.application.dto.GroupReportCommand;
import com.crowded.jobs.report.domain.exception.AiUnavailableException;
import com.crowded.jobs.report.domain.exception.InvalidAiAnswerException;
import com.crowded.jobs.report.domain.model.Report;
import com.crowded.jobs.report.domain.model.ReportGroup;
import com.crowded.jobs.report.domain.model.ReportsGrouped;
import com.crowded.jobs.report.domain.repository.AiBudget;
import com.crowded.jobs.report.domain.repository.GroupingResults;
import com.crowded.jobs.report.domain.repository.ReportRepository;
import com.crowded.jobs.report.domain.repository.SimilarReportFinder;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Finds the incident a new report belongs to (ADR 0026): the AI compares it with the event's recent
 * ones and, when the AI cannot, the same category, place and time window decide. A report the AI is
 * not sure about stays alone. It only says what belongs together: Core makes the incidents.
 */
@Service
public class ReportGrouping {

  private static final Logger log = LoggerFactory.getLogger(ReportGrouping.class);

  /** The most recent incidents a report is compared with, which bounds a request to the AI. */
  static final int MAX_CANDIDATES = 10;

  /** How long the AI is left alone after it failed, so a burst of reports does not wait for it. */
  static final Duration AI_PAUSE = Duration.ofMinutes(1);

  private final ReportRepository reports;
  private final SimilarReportFinder ai;
  private final AiBudget budget;
  private final GroupingResults results;
  private final Duration window;
  private final Clock clock;
  private final MeterRegistry meters;

  private volatile Instant aiPausedUntil = Instant.MIN;

  ReportGrouping(
      ReportRepository reports,
      SimilarReportFinder ai,
      AiBudget budget,
      GroupingResults results,
      @Value("${crowded.grouping.window:30m}") Duration window,
      Clock clock,
      MeterRegistry meters) {
    this.reports = reports;
    this.ai = ai;
    this.budget = budget;
    this.results = results;
    this.window = window;
    this.clock = clock;
    this.meters = meters;
  }

  /** Tells Core which reports the new one belongs with; nothing when it is already grouped. */
  public void group(GroupReportCommand command) {
    Optional<Report> found = reports.findById(command.reportId());
    if (found.isEmpty() || found.get().isGrouped()) {
      log.info("Report {} is gone or already in an incident", command.reportId());
      return;
    }
    Report report = found.get();
    List<ReportGroup> candidates =
        report.isComparable()
            ? ReportGroup.of(reports.findAround(report, window)).stream()
                .limit(MAX_CANDIDATES)
                .toList()
            : List.of();
    ReportsGrouped result = decide(command.messageId(), report, candidates);
    results.publish(result);
    int together = result.groups().getFirst().reportIds().size();
    log.info(
        "Report {} of event {} is with {} other(s), of {} candidate(s), by {}",
        report.getId(),
        report.getEventId(),
        together - 1,
        candidates.size(),
        result.groupingMethod());
  }

  private ReportsGrouped decide(UUID messageId, Report report, List<ReportGroup> candidates) {
    if (candidates.isEmpty()) {
      return counted("none", ReportsGrouped.alone(messageId, report));
    }
    if (!clock.instant().isBefore(aiPausedUntil) && budget.tryTake(report.getEventId())) {
      try {
        return counted(
            "ai",
            ai.find(report, candidates)
                .map(similar -> ReportsGrouped.byAi(messageId, report, similar))
                .orElseGet(() -> ReportsGrouped.alone(messageId, report)));
      } catch (AiUnavailableException e) {
        aiPausedUntil = clock.instant().plus(AI_PAUSE);
        log.warn("The AI is unavailable: grouping report {} by rules", report.getId(), e);
      } catch (InvalidAiAnswerException e) {
        log.warn("Discarded the AI's answer: grouping report {} by rules", report.getId(), e);
      }
    }
    return counted(
        "rules",
        candidates.stream()
            .filter(group -> group.isAlike(report, window))
            .findFirst()
            .map(group -> ReportsGrouped.byRules(messageId, report, group))
            .orElseGet(() -> ReportsGrouped.alone(messageId, report)));
  }

  /** Counts who decided: the AI, the rules, or none when there was nothing to compare with. */
  private ReportsGrouped counted(String decidedBy, ReportsGrouped result) {
    boolean grouped = result.groups().getFirst().reportIds().size() > 1;
    Counter.builder("crowded.grouping.decisions")
        .description("Reports compared with an event's recent ones, by who decided")
        .tag("by", decidedBy)
        .tag("outcome", grouped ? "grouped" : "alone")
        .register(meters)
        .increment();
    return result;
  }
}
