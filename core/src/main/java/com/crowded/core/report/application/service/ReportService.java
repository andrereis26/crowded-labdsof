package com.crowded.core.report.application.service;

import com.crowded.core.connection.domain.repository.ConnectionRepository;
import com.crowded.core.event.domain.model.Coordinates;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.model.ReportCategory;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.event.domain.repository.ReportCategoryRepository;
import com.crowded.core.outbox.application.service.ReportAnnouncer;
import com.crowded.core.report.application.dto.SubmitReportCommand;
import com.crowded.core.report.application.dto.SubmittedReport;
import com.crowded.core.report.domain.model.Report;
import com.crowded.core.report.domain.model.ReportDescription;
import com.crowded.core.report.domain.model.ReportDetail;
import com.crowded.core.report.domain.model.ReportPhoto;
import com.crowded.core.report.domain.repository.ReportPhotoRepository;
import com.crowded.core.report.domain.repository.ReportRepository;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.NotFoundException;
import com.crowded.core.shared.domain.exception.TooManyRequestsException;
import com.crowded.core.shared.domain.repository.RateLimiter;
import com.crowded.core.user.domain.model.User;
import com.crowded.core.user.domain.repository.UserRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A participant's reports about an event they are connected to, and who may see their photos. Logs
 * never name the reporter together with a report, so the reporter stays anonymous.
 */
@Service
public class ReportService {

  private static final Logger log = LoggerFactory.getLogger(ReportService.class);

  private static final Duration RATE_WINDOW = Duration.ofHours(1);

  private final EventRepository events;
  private final ReportCategoryRepository categories;
  private final UserRepository users;
  private final ConnectionRepository connections;
  private final ReportRepository reports;
  private final ReportPhotoRepository photos;
  private final ReportAnnouncer announcer;
  private final ConfirmationSampler sampler;
  private final RateLimiter limiter;
  private final int reportsPerHour;
  private final Clock clock;
  private final MeterRegistry meters;

  ReportService(
      EventRepository events,
      ReportCategoryRepository categories,
      UserRepository users,
      ConnectionRepository connections,
      ReportRepository reports,
      ReportPhotoRepository photos,
      ReportAnnouncer announcer,
      ConfirmationSampler sampler,
      RateLimiter limiter,
      @Value("${crowded.rate-limits.reports-per-user:10}") int reportsPerHour,
      Clock clock,
      MeterRegistry meters) {
    this.events = events;
    this.categories = categories;
    this.users = users;
    this.connections = connections;
    this.reports = reports;
    this.photos = photos;
    this.announcer = announcer;
    this.sampler = sampler;
    this.limiter = limiter;
    this.reportsPerHour = reportsPerHour;
    this.clock = clock;
    this.meters = meters;
  }

  /**
   * Stores the report, with its photo, hands it to the organization and asks other participants to
   * confirm it when its category asks for that.
   *
   * @throws NotFoundException when the event or the category does not exist
   * @throws NotAllowedException when the user is not a participant connected to the event, or is
   *     not near the venue
   * @throws TooManyRequestsException when they reported too much in the last hour
   * @throws com.crowded.core.shared.domain.exception.RuleViolationException when the report or its
   *     photo is not valid
   * @throws com.crowded.core.shared.domain.exception.ConflictException when the event is cancelled
   *     or ended
   */
  @Transactional
  public SubmittedReport submit(SubmitReportCommand command) {
    Event event =
        events
            .findById(command.eventId())
            .orElseThrow(() -> new NotFoundException("EVENT_NOT_FOUND", "There is no such event."));
    boolean participant =
        users.findById(command.userId()).map(User::isParticipant).orElse(false)
            && connections.isConnected(command.userId(), event.getId());
    if (!participant) {
      log.warn("Refused a report at event {}: not a connected participant", event.getId());
      count("crowded.access.refused", "access", "report");
      throw new NotAllowedException(
          "NOT_CONNECTED", "Only participants connected to this event can report.");
    }
    if (!limiter.tryAcquire("reports:" + command.userId(), reportsPerHour, RATE_WINDOW)) {
      log.warn("Refused a report at event {}: too many in the last hour", event.getId());
      count("crowded.reports.refused", "reason", "rate_limited");
      throw new TooManyRequestsException(
          "RATE_LIMITED", "You sent too many reports. Try again later.");
    }
    ReportCategory category =
        categories.findAll().stream()
            .filter(c -> c.code().equals(command.categoryCode()))
            .findFirst()
            .orElseThrow(
                () ->
                    new NotFoundException(
                        "REPORT_CATEGORY_UNKNOWN", "There is no such report category."));
    Instant now = clock.instant();
    Report report =
        Report.submit(
            event,
            category,
            command.userId(),
            new ReportDetail(
                command.reportedCrowdLevel(),
                command.reportedQueuePoint(),
                command.reportedWaitMinutes()),
            ReportDescription.ofNullable(command.description()),
            Coordinates.ofNullable(command.latitude(), command.longitude()),
            now);
    ReportPhoto photo =
        command.photo() == null ? null : ReportPhoto.attach(report, command.photo());
    reports.add(report);
    if (photo != null) {
      photos.add(photo);
    }
    announcer.submitted(event.getId(), report.getId());
    sampler.sample(report, event, now);
    boolean prompts = event.getConfirmations().promptsFor(category.code());
    count("crowded.reports.submitted", "category", category.code());
    log.info(
        "Accepted {} report {} at event {}: photo={} confirmation={}",
        category.code(),
        report.getId(),
        event.getId(),
        photo != null,
        prompts);
    return new SubmittedReport(report.getId(), report.isLocationVerified(), prompts);
  }

  /**
   * The report's photo, for its reporter or the event's organization.
   *
   * @throws NotFoundException when there is no photo, or the user may not see it
   */
  @Transactional(readOnly = true)
  public ReportPhoto photo(UUID userId, UUID reportId) {
    Report report = reports.findById(reportId).orElseThrow(ReportService::noPhoto);
    Event event = events.findById(report.getEventId()).orElseThrow(ReportService::noPhoto);
    User user = users.findById(userId).orElseThrow(ReportService::noPhoto);
    try {
      report.checkPhotoCanBeSeenBy(user, event);
    } catch (NotFoundException e) {
      log.warn("Refused the photo of report {}: not its reporter or organization", reportId);
      count("crowded.access.refused", "access", "report_photo");
      throw e;
    }
    return photos.findByReportId(reportId).orElseThrow(ReportService::noPhoto);
  }

  private static NotFoundException noPhoto() {
    return new NotFoundException("REPORT_PHOTO_NOT_FOUND", "There is no such photo.");
  }

  private void count(String name, String tag, String value) {
    Counter.builder(name).tag(tag, value).register(meters).increment();
  }
}
