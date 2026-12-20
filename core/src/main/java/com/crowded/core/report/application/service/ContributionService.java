package com.crowded.core.report.application.service;

import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.report.application.dto.Contribution;
import com.crowded.core.report.application.dto.ContributionRecognition;
import com.crowded.core.report.application.dto.ContributionType;
import com.crowded.core.report.domain.model.Confirmation;
import com.crowded.core.report.domain.model.Incident;
import com.crowded.core.report.domain.model.Recognition;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.repository.ConfirmationRepository;
import com.crowded.core.report.domain.repository.IncidentRepository;
import com.crowded.core.report.domain.repository.RecognitionRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A participant's private history: the reports they sent and their answers about others', with what
 * came of each and the recognitions they received. Nobody else can read it.
 */
@Service
public class ContributionService {

  private final ReportRepository reports;
  private final ConfirmationRepository confirmations;
  private final RecognitionRepository recognitions;
  private final IncidentRepository incidents;
  private final EventRepository events;

  ContributionService(
      ReportRepository reports,
      ConfirmationRepository confirmations,
      RecognitionRepository recognitions,
      IncidentRepository incidents,
      EventRepository events) {
    this.reports = reports;
    this.confirmations = confirmations;
    this.recognitions = recognitions;
    this.incidents = incidents;
    this.events = events;
  }

  /** The contributions of {@code userId}, the newest first; empty when they have none. */
  @Transactional(readOnly = true)
  public List<Contribution> list(UUID userId) {
    List<Report> own = reports.findByReporter(userId);
    List<Confirmation> answers = confirmations.findByUser(userId);
    Set<UUID> ownIds = own.stream().map(Report::getId).collect(Collectors.toSet());
    List<UUID> answeredIds =
        answers.stream().map(Confirmation::getReportId).filter(id -> !ownIds.contains(id)).toList();
    Map<UUID, Report> byId =
        Stream.concat(own.stream(), reports.findAllById(answeredIds).stream())
            .collect(Collectors.toMap(Report::getId, Function.identity(), (a, b) -> a));

    Map<UUID, Event> eventsById =
        index(
            events.findAllById(byId.values().stream().map(Report::getEventId).distinct().toList()),
            Event::getId);
    Map<UUID, Incident> incidentsById =
        index(
            incidents.findAllById(
                byId.values().stream()
                    .map(Report::getIncidentId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList()),
            Incident::getId);
    Map<UUID, Integer> yes = confirmations.countYesByReports(byId.keySet());
    Map<UUID, Recognition> recognized =
        index(recognitions.findByReports(ownIds), Recognition::getReportId);

    List<Contribution> history = new ArrayList<>();
    for (Report report : own) {
      Incident incident = incidentsById.get(report.getIncidentId());
      history.add(
          view(
              ContributionType.REPORT,
              report.getId(),
              report,
              report.getDescription() == null ? null : report.getDescription().text(),
              report.getReportedAt(),
              null,
              eventsById,
              incident,
              yes,
              recognitionOf(recognized.get(report.getId()), report, incident)));
    }
    for (Confirmation answer : answers) {
      Report report = byId.get(answer.getReportId());
      if (report != null) {
        history.add(
            view(
                ContributionType.CONFIRMATION,
                answer.getId(),
                report,
                null,
                answer.getAnsweredAt(),
                answer,
                eventsById,
                incidentsById.get(report.getIncidentId()),
                yes,
                null));
      }
    }
    history.sort(Comparator.comparing(Contribution::at).reversed());
    return history;
  }

  private static Contribution view(
      ContributionType type,
      UUID id,
      Report report,
      String description,
      Instant at,
      Confirmation answer,
      Map<UUID, Event> eventsById,
      Incident incident,
      Map<UUID, Integer> yes,
      ContributionRecognition recognition) {
    Event event = eventsById.get(report.getEventId());
    return new Contribution(
        type,
        id,
        report.getId(),
        report.getEventId(),
        event == null ? null : event.getProfile().name(),
        report.getCategoryCode(),
        description,
        at,
        answer == null ? null : answer.getAnswer(),
        yes.getOrDefault(report.getId(), 0),
        event != null && report.isConfirmedAt(event),
        incident == null ? null : incident.getStatus(),
        recognition);
  }

  private static ContributionRecognition recognitionOf(
      Recognition recognition, Report report, Incident incident) {
    if (recognition == null) {
      return null;
    }
    Duration resolvedAfter =
        incident == null ? null : incident.resolvedAfter(report.getReportedAt());
    return new ContributionRecognition(
        recognition.getId(),
        recognition.getImpact(),
        recognition.getReachedUsers(),
        recognition.getGrantedAt(),
        resolvedAfter == null ? null : resolvedAfter.toMinutes());
  }

  private static <T> Map<UUID, T> index(List<T> items, Function<T, UUID> key) {
    return items.stream().collect(Collectors.toMap(key, Function.identity(), (a, b) -> a));
  }
}
