package com.crowded.core.report.application.service;

import com.crowded.core.audit.application.service.AuditLog;
import com.crowded.core.event.application.service.EventAccess;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.outbox.application.service.NotificationRequester;
import com.crowded.core.report.application.dto.RecognitionResult;
import com.crowded.core.report.domain.model.Incident;
import com.crowded.core.report.domain.model.Recognition;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.repository.IncidentRepository;
import com.crowded.core.report.domain.repository.RecognitionRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.NotFoundException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The organization marks a report as helpful: audited, and told only to its reporter, with what it
 * led to. The reporter is never named in a response or a log.
 */
@Service
public class RecognitionService {

  private static final Logger log = LoggerFactory.getLogger(RecognitionService.class);

  /** Notification type of a recognition (API Outline, Messages). */
  static final String RECOGNITION = "RECOGNITION";

  private final ReportRepository reports;
  private final EventRepository events;
  private final EventAccess access;
  private final IncidentRepository incidents;
  private final RecognitionRepository recognitions;
  private final NotificationRequester notifications;
  private final AuditLog audit;
  private final MeterRegistry meters;
  private final Clock clock;

  RecognitionService(
      ReportRepository reports,
      EventRepository events,
      EventAccess access,
      IncidentRepository incidents,
      RecognitionRepository recognitions,
      NotificationRequester notifications,
      AuditLog audit,
      MeterRegistry meters,
      Clock clock) {
    this.reports = reports;
    this.events = events;
    this.access = access;
    this.incidents = incidents;
    this.recognitions = recognitions;
    this.notifications = notifications;
    this.audit = audit;
    this.meters = meters;
    this.clock = clock;
  }

  /**
   * Marks the report as helpful, records it in the audit log and asks Notifications to tell its
   * reporter, all in one transaction. Whether they are told depends on their notification settings;
   * the recognition is kept either way.
   *
   * @throws NotFoundException when the report, or the incident it was grouped into, does not exist
   * @throws NotAllowedException when the user is not an active member of the organization of its
   *     event
   * @throws ConflictException when it was already marked as helpful
   */
  @Transactional
  public RecognitionResult markHelpful(UUID userId, UUID reportId) {
    Report report =
        reports
            .findById(reportId)
            .orElseThrow(
                () -> new NotFoundException("REPORT_NOT_FOUND", "There is no such report."));
    Event event =
        events
            .findById(report.getEventId())
            .orElseThrow(
                () -> new NotFoundException("REPORT_NOT_FOUND", "There is no such report."));
    access.checkManager(userId, event);

    Incident incident =
        report.getIncidentId() == null
            ? null
            : incidents
                .findById(report.getIncidentId())
                .orElseThrow(
                    () ->
                        new NotFoundException("INCIDENT_NOT_FOUND", "There is no such incident."));
    OptionalInt reached =
        incident == null ? OptionalInt.empty() : incidents.usersReachedByAlerts(incident.getId());
    Recognition recognition =
        report.markHelpful(
            incident,
            reached.isPresent() ? reached.getAsInt() : null,
            recognitions.existsForReport(reportId),
            clock.instant());
    recognitions.add(recognition);
    // Nobody is told about a report whose sender deleted their account.
    notifications.requestFor(
        RECOGNITION,
        event.getId(),
        recognition.getId(),
        report.getReporterId() == null ? List.of() : List.of(report.getReporterId()));
    Map<String, Object> details = new HashMap<>();
    details.put("reportId", reportId.toString());
    details.put("impact", recognition.getImpact().name());
    if (recognition.getReachedUsers() != null) {
      details.put("reachedUsers", recognition.getReachedUsers());
    }
    audit.record(
        userId,
        event.getId(),
        "REPORT_MARKED_HELPFUL",
        "Recognition",
        recognition.getId(),
        details);
    Counter.builder("crowded.reports.recognized")
        .description("Reports marked as helpful by organizations")
        .tag("impact", recognition.getImpact().name())
        .register(meters)
        .increment();
    log.info(
        "Marked report {} of event {} as helpful ({}) by user {}",
        reportId,
        event.getId(),
        recognition.getImpact(),
        userId);
    return new RecognitionResult(
        recognition.getId(), recognition.getImpact(), recognition.getReachedUsers());
  }
}
