package com.crowded.core.report.application.service;

import com.crowded.core.connection.domain.repository.ConnectionRepository;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.outbox.application.service.NotificationRequester;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.repository.ConfirmationPromptRepository;
import com.crowded.core.report.domain.repository.ConfirmationRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Chooses at random who is asked to confirm a report, when it arrives and again while it lacks
 * answers, and asks Notifications to prompt them. Logs name no participant.
 */
@Service
public class ConfirmationSampler {

  private static final Logger log = LoggerFactory.getLogger(ConfirmationSampler.class);

  /** The notification type Notifications prompts with. */
  static final String CONFIRMATION_REQUEST = "CONFIRMATION_REQUEST";

  private final ReportRepository reports;
  private final EventRepository events;
  private final ConfirmationRepository confirmations;
  private final ConfirmationPromptRepository prompts;
  private final ConnectionRepository connections;
  private final NotificationRequester notifier;
  private final Clock clock;
  private final MeterRegistry meters;

  ConfirmationSampler(
      ReportRepository reports,
      EventRepository events,
      ConfirmationRepository confirmations,
      ConfirmationPromptRepository prompts,
      ConnectionRepository connections,
      NotificationRequester notifier,
      Clock clock,
      MeterRegistry meters) {
    this.reports = reports;
    this.events = events;
    this.confirmations = confirmations;
    this.prompts = prompts;
    this.connections = connections;
    this.notifier = notifier;
    this.clock = clock;
    this.meters = meters;
  }

  /**
   * Asks as many participants as {@code report} still needs to confirm it, in the caller's
   * transaction, and returns how many were asked.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public int sample(Report report, Event event, Instant now) {
    int needed = report.promptsNeeded(event, confirmations.countByReport(report.getId()), now);
    if (needed == 0) {
      return 0;
    }
    List<UUID> chosen =
        prompts.pickCandidates(
            event.getId(),
            report.getId(),
            report.getReporterId(),
            now.minus(event.getConfirmations().rules().promptInterval()),
            needed);
    if (chosen.isEmpty()) {
      return 0;
    }
    prompts.addAll(report.getId(), chosen, now);
    connections.markPrompted(event.getId(), chosen, now);
    notifier.requestFor(CONFIRMATION_REQUEST, event.getId(), report.getId(), chosen);
    Counter.builder("crowded.confirmations.prompted").register(meters).increment(chosen.size());
    log.info(
        "Asked {} of {} participant(s) needed to confirm report {} at event {}",
        chosen.size(),
        needed,
        report.getId(),
        event.getId());
    return chosen.size();
  }

  /**
   * Asks more participants about the recent reports that still lack answers, and returns how many
   * were asked. Each report is locked meanwhile, so replicas running it at once skip each other's.
   */
  @Transactional
  public int topUp() {
    Instant now = clock.instant();
    Map<UUID, Optional<Event>> byId = new HashMap<>();
    int asked = 0;
    for (Report report : reports.lockReportedSince(now.minus(Report.PROMPT_WINDOW))) {
      Optional<Event> event = byId.computeIfAbsent(report.getEventId(), events::findById);
      if (event.isPresent()) {
        asked += sample(report, event.get(), now);
      }
    }
    return asked;
  }
}
