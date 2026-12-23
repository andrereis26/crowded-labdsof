package com.crowded.notifications.notification.application.service;

import com.crowded.notifications.notification.application.dto.NotifyParticipantsCommand;
import com.crowded.notifications.notification.domain.exception.CauseNotFoundException;
import com.crowded.notifications.notification.domain.model.Notification;
import com.crowded.notifications.notification.domain.model.NotificationText;
import com.crowded.notifications.notification.domain.model.OfficialChange;
import com.crowded.notifications.notification.domain.model.PushDelivery;
import com.crowded.notifications.notification.domain.model.Recipient;
import com.crowded.notifications.notification.domain.repository.ConnectionRepository;
import com.crowded.notifications.notification.domain.repository.IncidentRepository;
import com.crowded.notifications.notification.domain.repository.NotificationAnnouncements;
import com.crowded.notifications.notification.domain.repository.NotificationRepository;
import com.crowded.notifications.notification.domain.repository.OfficialChangeRepository;
import com.crowded.notifications.notification.domain.repository.OperationalAlertRepository;
import com.crowded.notifications.notification.domain.repository.OrganizationSurveyRepository;
import com.crowded.notifications.notification.domain.repository.PushDeliveryRepository;
import com.crowded.notifications.notification.domain.repository.PushDeviceRepository;
import com.crowded.notifications.notification.domain.repository.RecognitionRepository;
import com.crowded.notifications.notification.domain.repository.ReportToConfirmRepository;
import com.crowded.notifications.notification.domain.repository.WeatherWarningRepository;
import com.crowded.notifications.notification.domain.service.RecipientSelector;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Notifies the participants connected to an event of an official change, an operational alert, an
 * urgent organization survey, an IPMA weather warning or a report to confirm, the reporters of an
 * incident of its new status, and a reporter that their report was marked as helpful, once per
 * participant however often the request arrives.
 */
@Service
public class ParticipantNotifier {

  private static final Logger log = LoggerFactory.getLogger(ParticipantNotifier.class);

  private final OfficialChangeRepository changes;
  private final OperationalAlertRepository alerts;
  private final OrganizationSurveyRepository surveys;
  private final WeatherWarningRepository warnings;
  private final ReportToConfirmRepository reports;
  private final IncidentRepository incidents;
  private final RecognitionRepository recognitions;
  private final ConnectionRepository connections;
  private final NotificationRepository notifications;
  private final NotificationAnnouncements announcements;
  private final PushDeviceRepository devices;
  private final PushDeliveryRepository pushes;
  private final Clock clock;

  ParticipantNotifier(
      OfficialChangeRepository changes,
      OperationalAlertRepository alerts,
      OrganizationSurveyRepository surveys,
      WeatherWarningRepository warnings,
      ReportToConfirmRepository reports,
      IncidentRepository incidents,
      RecognitionRepository recognitions,
      ConnectionRepository connections,
      NotificationRepository notifications,
      NotificationAnnouncements announcements,
      PushDeviceRepository devices,
      PushDeliveryRepository pushes,
      Clock clock) {
    this.changes = changes;
    this.alerts = alerts;
    this.surveys = surveys;
    this.warnings = warnings;
    this.reports = reports;
    this.incidents = incidents;
    this.recognitions = recognitions;
    this.connections = connections;
    this.notifications = notifications;
    this.announcements = announcements;
    this.devices = devices;
    this.pushes = pushes;
    this.clock = clock;
  }

  /**
   * Stores one notification per participant who wants it, in one transaction, with a push to each
   * of their devices, and announces each one stored to the live streams once it commits. A
   * notification that already existed is not announced or pushed again, so a redelivered message
   * shows no second banner.
   *
   * @return how many notifications were stored; none for a request already processed
   * @throws CauseNotFoundException when the event has no such change, alert, survey, warning,
   *     report, incident or recognition
   */
  @Transactional
  public int notify(NotifyParticipantsCommand command) {
    Function<Recipient, NotificationText> text = textOf(command);
    List<Recipient> recipients =
        RecipientSelector.select(
            connections.findByEvent(command.eventId(), command.type()), command.userIds());
    Instant now = clock.instant();
    int stored = 0;
    for (Recipient recipient : recipients) {
      Notification notification =
          Notification.create(
              command.messageId(),
              recipient,
              command.eventId(),
              command.type(),
              command.causeId(),
              text.apply(recipient),
              now);
      if (notifications.addIfAbsent(notification)) {
        pushes.addAll(
            devices.findByUser(recipient.userId()).stream()
                .map(device -> PushDelivery.schedule(notification, device, now))
                .toList());
        announcements.announce(notification.getId());
        stored++;
      }
    }
    log.info(
        "Message {}: {} notification(s) of {} {} for {} recipient(s) of event {}",
        command.messageId(),
        stored,
        command.type(),
        command.causeId(),
        recipients.size(),
        command.eventId());
    return stored;
  }

  /**
   * What each recipient reads, from the change, alert, survey, warning, report, incident or
   * recognition behind it.
   */
  private Function<Recipient, NotificationText> textOf(NotifyParticipantsCommand command) {
    return switch (command.type()) {
      case OFFICIAL_CHANGE -> {
        OfficialChange change =
            changes
                .findById(command.causeId())
                .filter(found -> found.isOf(command.eventId()))
                .orElseThrow(() -> notFound(command));
        yield change::describeFor;
      }
      case OPERATIONAL_ALERT -> {
        NotificationText alert =
            alerts
                .findById(command.causeId())
                .filter(found -> found.isOf(command.eventId()))
                .orElseThrow(() -> notFound(command))
                .describe();
        yield recipient -> alert;
      }
      case ORGANIZATION_SURVEY -> {
        NotificationText survey =
            surveys
                .findById(command.causeId())
                .filter(found -> found.isOf(command.eventId()))
                .orElseThrow(() -> notFound(command))
                .describe();
        yield recipient -> survey;
      }
      case WEATHER_WARNING -> {
        NotificationText warning =
            warnings
                .findById(command.causeId())
                .filter(found -> found.isOf(command.eventId()))
                .orElseThrow(() -> notFound(command))
                .describe();
        yield recipient -> warning;
      }
      case CONFIRMATION_REQUEST -> {
        NotificationText prompt =
            reports
                .findById(command.causeId())
                .filter(found -> found.isOf(command.eventId()))
                .orElseThrow(() -> notFound(command))
                .describe();
        yield recipient -> prompt;
      }
      case INCIDENT_STATUS -> {
        NotificationText incident =
            incidents
                .findById(command.causeId())
                .filter(found -> found.isOf(command.eventId()))
                .orElseThrow(() -> notFound(command))
                .describe();
        yield recipient -> incident;
      }
      case RECOGNITION -> {
        NotificationText recognition =
            recognitions
                .findById(command.causeId())
                .filter(found -> found.isOf(command.eventId()))
                .orElseThrow(() -> notFound(command))
                .describe();
        yield recipient -> recognition;
      }
    };
  }

  private static CauseNotFoundException notFound(NotifyParticipantsCommand command) {
    return new CauseNotFoundException(command.eventId(), command.causeId());
  }
}
