package com.crowded.core.event.application.service;

import com.crowded.core.audit.application.service.AuditLog;
import com.crowded.core.event.application.dto.AnswerSurveyCommand;
import com.crowded.core.event.application.dto.PublishSurveyCommand;
import com.crowded.core.event.application.dto.SurveyView;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.model.EventSurvey;
import com.crowded.core.event.domain.model.SurveyResponse;
import com.crowded.core.event.domain.model.SurveyResults;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.event.domain.repository.EventSurveyRepository;
import com.crowded.core.event.domain.repository.SurveyResponseRepository;
import com.crowded.core.outbox.application.service.NotificationRequester;
import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.NotFoundException;
import com.crowded.core.shared.domain.exception.RuleViolationException;
import com.crowded.core.user.domain.model.User;
import com.crowded.core.user.domain.repository.UserRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The surveys an organization publishes on its event's page and the answers of the participants
 * connected to it. Members see the results, never who answered; logs never name who answered.
 */
@Service
public class SurveyService {

  private static final Logger log = LoggerFactory.getLogger(SurveyService.class);

  /** Notification type of an urgent survey (API Outline, Messages). */
  static final String ORGANIZATION_SURVEY = "ORGANIZATION_SURVEY";

  private final EventRepository events;
  private final EventSurveyRepository surveys;
  private final SurveyResponseRepository responses;
  private final EventAccess access;
  private final UserRepository users;
  private final NotificationRequester notifications;
  private final AuditLog audit;
  private final Clock clock;
  private final MeterRegistry meters;

  SurveyService(
      EventRepository events,
      EventSurveyRepository surveys,
      SurveyResponseRepository responses,
      EventAccess access,
      UserRepository users,
      NotificationRequester notifications,
      AuditLog audit,
      Clock clock,
      MeterRegistry meters) {
    this.events = events;
    this.surveys = surveys;
    this.responses = responses;
    this.access = access;
    this.users = users;
    this.notifications = notifications;
    this.audit = audit;
    this.clock = clock;
    this.meters = meters;
  }

  /**
   * Publishes the command's survey, audits it and, when it is urgent, asks Notifications to notify
   * the connected participants who want organization surveys, all in one transaction.
   *
   * @return the survey as its organization sees it, without answers yet
   * @throws NotFoundException when the event does not exist
   * @throws NotAllowedException when the user is not an active member of its organization
   * @throws RuleViolationException when the survey is invalid
   * @throws ConflictException when the event is cancelled or ended
   */
  @Transactional
  public SurveyView publish(PublishSurveyCommand command) {
    Event event =
        events
            .findById(command.eventId())
            .orElseThrow(() -> new NotFoundException("EVENT_NOT_FOUND", "There is no such event."));
    access.checkManager(command.userId(), event);

    Instant now = clock.instant();
    EventSurvey survey =
        event.publishSurvey(
            command.type(),
            command.text(),
            command.options(),
            command.urgent(),
            command.closesAt(),
            now);
    surveys.save(survey);
    if (survey.notifiesParticipants()) {
      notifications.request(ORGANIZATION_SURVEY, event.getId(), survey.getId());
    }
    audit.record(
        command.userId(),
        event.getId(),
        "SURVEY_PUBLISHED",
        "EventSurvey",
        survey.getId(),
        Map.of("type", survey.getType().name(), "urgent", survey.isUrgent()));
    Counter.builder("crowded.surveys.published")
        .description("Surveys published by organizations")
        .tag("type", survey.getType().name())
        .tag("urgent", String.valueOf(survey.isUrgent()))
        .register(meters)
        .increment();
    log.info(
        "Published {} survey {} (urgent: {}) on event {} by user {}",
        survey.getType(),
        survey.getId(),
        survey.isUrgent(),
        event.getId(),
        command.userId());
    return view(survey, now, null, survey.results(List.of()));
  }

  /**
   * The event's surveys, the newest first: with the user's own answer for a participant, and with
   * the results for a member of its organization.
   *
   * @throws NotFoundException when the event does not exist
   * @throws NotAllowedException when the user may not see the event
   */
  @Transactional(readOnly = true)
  public List<SurveyView> list(UUID userId, UUID eventId) {
    Event event = access.viewable(userId, eventId);
    List<EventSurvey> found = surveys.findByEvent(eventId);
    Instant now = clock.instant();
    if (access.manages(userId, event)) {
      Map<UUID, List<String>> answers = responses.findAnswersByEvent(eventId);
      return found.stream()
          .map(
              survey ->
                  view(
                      survey,
                      now,
                      null,
                      survey.results(answers.getOrDefault(survey.getId(), List.of()))))
          .toList();
    }
    Map<UUID, String> mine = responses.findAnswersOf(userId, eventId);
    return found.stream().map(survey -> view(survey, now, mine.get(survey.getId()), null)).toList();
  }

  /**
   * Records the participant's answer, replacing their earlier one.
   *
   * @throws NotFoundException when the survey does not exist
   * @throws NotAllowedException when the user is not a participant connected to its event
   * @throws ConflictException when the survey has closed
   * @throws RuleViolationException when the answer is invalid
   */
  @Transactional
  public SurveyResponse answer(AnswerSurveyCommand command) {
    EventSurvey survey =
        surveys
            .findById(command.surveyId())
            .orElseThrow(
                () -> new NotFoundException("SURVEY_NOT_FOUND", "There is no such survey."));
    access.viewable(command.userId(), survey.getEventId());
    User user =
        users
            .findById(command.userId())
            .orElseThrow(() -> new IllegalStateException("Viewer without an account"));
    SurveyResponse response = survey.answer(user, command.answer(), clock.instant());
    responses.save(response);
    Counter.builder("crowded.surveys.answered")
        .description("Answers participants gave to surveys")
        .tag("type", survey.getType().name())
        .register(meters)
        .increment();
    log.info("Recorded an answer to survey {} of event {}", survey.getId(), survey.getEventId());
    return response;
  }

  private static SurveyView view(
      EventSurvey survey, Instant now, String myAnswer, SurveyResults results) {
    return new SurveyView(
        survey.getId(),
        survey.getType(),
        survey.getText(),
        survey.getOptions(),
        survey.isUrgent(),
        survey.getPublishedAt(),
        survey.getClosesAt(),
        survey.isOpenAt(now),
        myAnswer,
        results);
  }
}
