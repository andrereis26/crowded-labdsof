package com.crowded.core.report.application.service;

import com.crowded.core.audit.application.service.AuditLog;
import com.crowded.core.event.application.service.EventAccess;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.event.domain.repository.EventUpdates;
import com.crowded.core.outbox.application.service.NotificationRequester;
import com.crowded.core.report.application.dto.IncidentOverview;
import com.crowded.core.report.application.dto.IncidentReport;
import com.crowded.core.report.domain.model.Incident;
import com.crowded.core.report.domain.model.IncidentStatus;
import com.crowded.core.report.domain.model.Recognition;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.repository.IncidentRepository;
import com.crowded.core.report.domain.repository.RecognitionRepository;
import com.crowded.core.report.domain.repository.ReportPhotoRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.NotFoundException;
import com.crowded.core.shared.domain.exception.RuleViolationException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The incidents of an event, for its organization: what was reported, and acknowledging or
 * resolving them, which is audited and notified to the reporters. Reporters are never named in a
 * response or a log.
 */
@Service
public class IncidentService {

  private static final Logger log = LoggerFactory.getLogger(IncidentService.class);

  /** Notification type of an incident's new status (API Outline, Messages). */
  static final String INCIDENT_STATUS = "INCIDENT_STATUS";

  private final EventRepository events;
  private final EventAccess access;
  private final IncidentRepository incidents;
  private final ReportRepository reports;
  private final ReportPhotoRepository photos;
  private final RecognitionRepository recognitions;
  private final NotificationRequester notifications;
  private final EventUpdates updates;
  private final AuditLog audit;
  private final MeterRegistry meters;
  private final Clock clock;

  IncidentService(
      EventRepository events,
      EventAccess access,
      IncidentRepository incidents,
      ReportRepository reports,
      ReportPhotoRepository photos,
      RecognitionRepository recognitions,
      NotificationRequester notifications,
      EventUpdates updates,
      AuditLog audit,
      MeterRegistry meters,
      Clock clock) {
    this.events = events;
    this.access = access;
    this.incidents = incidents;
    this.reports = reports;
    this.photos = photos;
    this.recognitions = recognitions;
    this.notifications = notifications;
    this.updates = updates;
    this.audit = audit;
    this.meters = meters;
    this.clock = clock;
  }

  /**
   * The event's incidents, the newest first, with their reports.
   *
   * @param status only the incidents in this status; null for all
   * @throws NotFoundException when the event does not exist
   * @throws NotAllowedException when the user is not an active member of its organization
   */
  @Transactional(readOnly = true)
  public List<IncidentOverview> list(UUID userId, UUID eventId, IncidentStatus status) {
    Event event =
        events
            .findById(eventId)
            .orElseThrow(() -> new NotFoundException("EVENT_NOT_FOUND", "There is no such event."));
    access.checkManager(userId, event);
    List<Incident> found =
        incidents.findByEvent(eventId).stream()
            .filter(incident -> status == null || incident.getStatus() == status)
            .toList();
    List<Report> grouped = reports.findByIncidents(found.stream().map(Incident::getId).toList());
    List<UUID> reportIds = grouped.stream().map(Report::getId).toList();
    Set<UUID> withPhoto = photos.findReportsWithPhoto(reportIds);
    Set<UUID> helpful =
        recognitions.findByReports(reportIds).stream()
            .map(Recognition::getReportId)
            .collect(Collectors.toSet());
    Map<UUID, List<IncidentReport>> byIncident =
        grouped.stream()
            .collect(
                Collectors.groupingBy(
                    Report::getIncidentId,
                    Collectors.mapping(
                        report -> toView(report, event, withPhoto, helpful), Collectors.toList())));
    return found.stream()
        .map(
            incident ->
                new IncidentOverview(
                    incident.getId(),
                    incident.getSummary(),
                    incident.getStatus(),
                    incident.getGroupingMethod(),
                    incident.getCreatedAt(),
                    byIncident.getOrDefault(incident.getId(), List.of())))
        .toList();
  }

  /**
   * Acknowledges or resolves the incident, records it in the audit log and asks Notifications to
   * tell its reporters, all in one transaction. Once it commits, the live dashboards of the event
   * are told to read its incidents again.
   *
   * @return the incident's new status
   * @throws NotFoundException when the incident does not exist
   * @throws NotAllowedException when the user is not an active member of the organization of its
   *     event
   * @throws RuleViolationException when {@code next} is open
   * @throws ConflictException when it is already in that status or resolved
   */
  @Transactional
  public IncidentStatus changeStatus(UUID userId, UUID incidentId, IncidentStatus next) {
    Incident incident =
        incidents
            .findByIdForUpdate(incidentId)
            .orElseThrow(
                () -> new NotFoundException("INCIDENT_NOT_FOUND", "There is no such incident."));
    Event event =
        events
            .findById(incident.getEventId())
            .orElseThrow(
                () -> new NotFoundException("INCIDENT_NOT_FOUND", "There is no such incident."));
    access.checkManager(userId, event);

    IncidentStatus previous = incident.getStatus();
    incident.moveTo(next, clock.instant());
    incidents.save(incident);
    List<UUID> reporters =
        reports.findByIncidents(List.of(incidentId)).stream()
            .map(Report::getReporterId)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
    notifications.requestFor(INCIDENT_STATUS, event.getId(), incidentId, reporters);
    updates.announce(event.getId());
    audit.record(
        userId,
        event.getId(),
        "INCIDENT_" + next.name(),
        "Incident",
        incidentId,
        Map.of("previousStatus", previous.name(), "reporters", reporters.size()));
    Counter.builder("crowded.incidents.status-changed")
        .description("Incidents acknowledged or resolved by organizations")
        .tag("status", next.name())
        .register(meters)
        .increment();
    log.info(
        "Moved incident {} of event {} from {} to {} by user {}; {} reporter(s) to notify",
        incidentId,
        event.getId(),
        previous,
        next,
        userId,
        reporters.size());
    return incident.getStatus();
  }

  private static IncidentReport toView(
      Report report, Event event, Set<UUID> withPhoto, Set<UUID> helpful) {
    return new IncidentReport(
        report.getId(),
        report.getCategoryCode(),
        report.getDescription() == null ? null : report.getDescription().text(),
        report.getDetail().crowdLevel(),
        report.getDetail().queuePoint(),
        report.getDetail().waitMinutes(),
        report.getReportedAt(),
        report.confidenceLevelAt(event),
        withPhoto.contains(report.getId()),
        helpful.contains(report.getId()));
  }
}
