package com.crowded.core.report.application.service;

import com.crowded.core.audit.application.service.AuditLog;
import com.crowded.core.event.application.service.EventAccess;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.model.ReportCategory;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.event.domain.repository.EventUpdates;
import com.crowded.core.event.domain.repository.ReportCategoryRepository;
import com.crowded.core.report.application.dto.ApplyGroupingCommand;
import com.crowded.core.report.application.dto.GroupedReports;
import com.crowded.core.report.domain.model.Incident;
import com.crowded.core.report.domain.model.IncidentSummary;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.repository.IncidentRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.NotFoundException;
import com.crowded.core.shared.domain.exception.RuleViolationException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Puts similar reports into one incident, as Jobs found them, and lets the organization split out
 * the wrong ones. Grouping only adds reports that are in no incident yet: it never takes one out of
 * an incident, so it never undoes a split, and never changes an incident's status.
 */
@Service
public class ReportGroupingService {

  private static final Logger log = LoggerFactory.getLogger(ReportGroupingService.class);

  private final EventRepository events;
  private final EventAccess access;
  private final IncidentRepository incidents;
  private final ReportRepository reports;
  private final ReportCategoryRepository categories;
  private final EventUpdates updates;
  private final AuditLog audit;
  private final MeterRegistry meters;
  private final Clock clock;

  ReportGroupingService(
      EventRepository events,
      EventAccess access,
      IncidentRepository incidents,
      ReportRepository reports,
      ReportCategoryRepository categories,
      EventUpdates updates,
      AuditLog audit,
      MeterRegistry meters,
      Clock clock) {
    this.events = events;
    this.access = access;
    this.incidents = incidents;
    this.reports = reports;
    this.categories = categories;
    this.updates = updates;
    this.audit = audit;
    this.meters = meters;
    this.clock = clock;
  }

  /**
   * Puts each group's reports into the incident one of them is already in, or into a new one. A
   * message that arrives again finds every report grouped and changes nothing. Once it commits, the
   * live dashboards of the event are told to read its incidents again.
   *
   * @throws RuleViolationException when the AI's summary is not a valid one
   */
  @Transactional
  public void apply(ApplyGroupingCommand command) {
    command.groups().forEach(group -> apply(command, group));
  }

  private void apply(ApplyGroupingCommand command, GroupedReports group) {
    List<Report> joining =
        reports.lockUngrouped(group.reportIds()).stream()
            .filter(report -> report.getEventId().equals(command.eventId()))
            .toList();
    if (joining.isEmpty()) {
      log.info("Nothing to group at event {}: already done", command.eventId());
      return;
    }
    IncidentSummary aiSummary =
        group.summary() == null ? null : new IncidentSummary(group.summary());
    Optional<Incident> existing = incidentOf(group.reportIds(), command.eventId());
    Incident incident =
        existing.orElseGet(
            () ->
                Incident.open(
                    command.eventId(),
                    aiSummary == null
                        ? IncidentSummary.describing(joining.getFirst(), categories.findAll())
                        : aiSummary,
                    command.groupingMethod(),
                    clock.instant()));
    if (aiSummary != null) {
      incident.summarizeWithAi(aiSummary);
    }
    incidents.save(incident);
    for (Report report : joining) {
      report.join(incident);
      reports.updateIncident(report);
    }
    updates.announce(command.eventId());
    Counter.builder("crowded.reports.grouped")
        .description("Reports put into an incident, by how they were grouped")
        .tag("method", command.groupingMethod().name())
        .tag("incident", existing.isPresent() ? "existing" : "new")
        .register(meters)
        .increment(joining.size());
    log.info(
        "Grouped {} report(s) into {} incident {} of event {} by {}",
        joining.size(),
        existing.isPresent() ? "the existing" : "the new",
        incident.getId(),
        command.eventId(),
        command.groupingMethod());
  }

  /** The incident that some of {@code reportIds} are in and that still takes reports, locked. */
  private Optional<Incident> incidentOf(Collection<UUID> reportIds, UUID eventId) {
    return reports.findAllById(reportIds).stream()
        .filter(report -> report.getEventId().equals(eventId))
        .map(Report::getIncidentId)
        .filter(Objects::nonNull)
        .distinct()
        .sorted()
        .flatMap(id -> incidents.findByIdForUpdate(id).stream())
        .filter(Incident::acceptsReports)
        .findFirst();
  }

  /**
   * Moves wrongly grouped reports of the incident to a new one, and records it in the audit log.
   * Their reporters are not notified: nothing was decided about what they reported. The live
   * dashboards are told as after a grouping.
   *
   * @return the new incident's id
   * @throws NotFoundException when the incident does not exist
   * @throws NotAllowedException when the user is not an active member of the organization of its
   *     event
   * @throws RuleViolationException when a report is not in the incident, or none would stay
   * @throws ConflictException when the incident is resolved
   */
  @Transactional
  public UUID split(UUID userId, UUID incidentId, Collection<UUID> reportIds) {
    Incident incident =
        incidents.findByIdForUpdate(incidentId).orElseThrow(ReportGroupingService::noIncident);
    Event event =
        events.findById(incident.getEventId()).orElseThrow(ReportGroupingService::noIncident);
    access.checkManager(userId, event);

    List<Report> grouped = reports.findByIncidents(List.of(incidentId));
    List<ReportCategory> known = categories.findAll();
    Incident separate = incident.splitOff(grouped, reportIds, known, clock.instant());
    incidents.save(separate);
    List<Report> moved =
        grouped.stream().filter(report -> separate.getId().equals(report.getIncidentId())).toList();
    moved.forEach(reports::updateIncident);
    updates.announce(event.getId());
    audit.record(
        userId,
        event.getId(),
        "INCIDENT_SPLIT",
        "Incident",
        incidentId,
        Map.of("newIncidentId", separate.getId().toString(), "reports", moved.size()));
    Counter.builder("crowded.incidents.split")
        .description("Incidents organizations split because reports were grouped wrongly")
        .tag("method", incident.getGroupingMethod().name())
        .register(meters)
        .increment();
    log.info(
        "Split {} report(s) of incident {} of event {} into incident {} by user {}",
        moved.size(),
        incidentId,
        event.getId(),
        separate.getId(),
        userId);
    return separate.getId();
  }

  private static NotFoundException noIncident() {
    return new NotFoundException("INCIDENT_NOT_FOUND", "There is no such incident.");
  }
}
