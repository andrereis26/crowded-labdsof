package com.crowded.core.report.application.service;

import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.event.domain.repository.EventUpdates;
import com.crowded.core.report.domain.model.ConfidenceRules;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.repository.ConfirmationRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the confidence of the reports up to date: when an answer arrives and as time passes. The
 * event page changes when the answers behind it do, and when a level falls.
 */
@Service
public class ConfidenceService {

  private static final Logger log = LoggerFactory.getLogger(ConfidenceService.class);

  private final ReportRepository reports;
  private final ConfirmationRepository confirmations;
  private final EventRepository events;
  private final EventUpdates updates;
  private final ConfidenceRules rules;
  private final Clock clock;

  ConfidenceService(
      ReportRepository reports,
      ConfirmationRepository confirmations,
      EventRepository events,
      EventUpdates updates,
      ConfidenceRules rules,
      Clock clock) {
    this.reports = reports;
    this.confirmations = confirmations;
    this.events = events;
    this.updates = updates;
    this.rules = rules;
    this.clock = clock;
  }

  /**
   * Works out {@code report}'s confidence again after an answer, stores it and announces the
   * event's page, which shows the answers. The report is locked first, so the answers of others
   * committed meanwhile are counted too.
   */
  @Transactional
  public void answered(Report report, Event event) {
    rescore(reports.lockById(report.getId()).orElse(report), event);
    updates.announce(event.getId());
  }

  /**
   * Lowers the confidence of the Medium and High reports as time passes, and announces the pages of
   * the events where a level fell.
   *
   * @return how many reports changed level
   */
  @Transactional
  public int decay() {
    int changed = 0;
    for (Report report : reports.lockConfident()) {
      Event event = events.findById(report.getEventId()).orElse(null);
      if (event != null && rescore(report, event)) {
        updates.announce(event.getId());
        changed++;
      }
    }
    if (changed > 0) {
      log.info("The confidence of {} report(s) fell to a lower level", changed);
    }
    return changed;
  }

  private boolean rescore(Report report, Event event) {
    boolean changed =
        report.rescore(
            rules,
            confirmations.tally(report.getId()),
            event.getConfirmations().rules().highConfidenceAnswers(),
            clock.instant());
    reports.updateConfidence(report);
    return changed;
  }
}
