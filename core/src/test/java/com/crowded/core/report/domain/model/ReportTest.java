package com.crowded.core.report.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.crowded.core.event.domain.model.Admission;
import com.crowded.core.event.domain.model.Capacity;
import com.crowded.core.event.domain.model.ConfirmationRules;
import com.crowded.core.event.domain.model.ConfirmationSettings;
import com.crowded.core.event.domain.model.Coordinates;
import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.event.domain.model.District;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.model.EventCode;
import com.crowded.core.event.domain.model.EventProfile;
import com.crowded.core.event.domain.model.EventState;
import com.crowded.core.event.domain.model.EventStatus;
import com.crowded.core.event.domain.model.EventType;
import com.crowded.core.event.domain.model.QueuePoints;
import com.crowded.core.event.domain.model.ReportCategory;
import com.crowded.core.event.domain.model.Schedule;
import com.crowded.core.event.domain.model.Venue;
import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.DomainException;
import com.crowded.core.shared.domain.exception.NotAllowedException;
import com.crowded.core.shared.domain.exception.NotFoundException;
import com.crowded.core.user.domain.model.Role;
import com.crowded.core.user.domain.model.User;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReportTest {

  private static final Instant NOW = Instant.parse("2026-12-12T20:00:00Z");
  private static final UUID ORGANIZATION = UUID.randomUUID();
  private static final UUID REPORTER = UUID.randomUUID();
  private static final ReportCategory CROWD =
      new ReportCategory("CROWD_LEVEL", "CROWD_LEVEL", false, true);
  private static final ReportCategory QUEUE =
      new ReportCategory("QUEUE_LENGTH", "QUEUE_LENGTH", false, true);
  private static final ReportCategory LOST =
      new ReportCategory("LOST_AND_FOUND", "LOST_AND_FOUND", true, false);
  private static final ReportCategory PROBLEM =
      new ReportCategory("ON_SITE_PROBLEM", "ON_SITE_PROBLEM", false, true);
  private static final Coordinates VENUE = new Coordinates(41.1700, -8.6800);
  private static final Coordinates NEAR = new Coordinates(41.1720, -8.6800);
  private static final Coordinates FAR = new Coordinates(41.2000, -8.6800);
  private static final ReportDetail NOTHING = new ReportDetail(null, null, null);

  @Test
  void acceptsAReportFromNearTheVenueWithoutKeepingTheLocation() {
    Report report = submit(event(EventStatus.ONGOING), PROBLEM, NOTHING, NEAR);

    assertThat(report.isLocationVerified()).isTrue();
    assertThat(report.getConfidence()).isEqualTo(new Confidence(0, ConfidenceLevel.LOW, NOW));
    assertThat(report.getReportedAt()).isEqualTo(NOW);
    assertThat(report.getReporterId()).isEqualTo(REPORTER);
  }

  @Test
  void checksOnlyTheApproximateLocation() {
    // 491 m from the venue, inside its 500 m, but rounded it is 511 m away.
    Coordinates edge = new Coordinates(41.1736, -8.6766);

    assertThatThrownBy(() -> submit(event(EventStatus.ONGOING), PROBLEM, NOTHING, edge))
        .isInstanceOfSatisfying(
            NotAllowedException.class, e -> assertThat(e.getCode()).isEqualTo("NOT_AT_VENUE"));
  }

  @Test
  void asksForConfirmationsOnlyWhileTheyAreNeeded() {
    Event event = event(EventStatus.ONGOING);
    Report queue = submit(event, QUEUE, new ReportDetail(null, "Porta C", 15), NEAR);

    assertThat(queue.promptsNeeded(event, 0, NOW)).isEqualTo(16);
    assertThat(queue.promptsNeeded(event, 7, NOW)).isEqualTo(2);
    assertThat(queue.promptsNeeded(event, 8, NOW)).isZero();
    assertThat(queue.promptsNeeded(event, 0, NOW.plus(Duration.ofMinutes(31)))).isZero();
    assertThat(queue.promptsNeeded(event(EventStatus.CANCELLED), 0, NOW)).isZero();
    assertThat(submit(event, PROBLEM, NOTHING, NEAR).promptsNeeded(event, 0, NOW)).isZero();
    assertThat(submit(event, LOST, NOTHING, null).promptsNeeded(event, 0, NOW)).isZero();
  }

  @Test
  void recordsTheAnswerOfAParticipantAskedAtTheVenue() {
    Event event = event(EventStatus.ONGOING);
    Report queue = submit(event, QUEUE, new ReportDetail(null, "Porta C", 15), NEAR);
    UUID other = UUID.randomUUID();

    Confirmation confirmation =
        queue.confirm(event, other, true, false, ConfirmationAnswer.NO, NEAR, NOW);

    assertThat(confirmation.getReportId()).isEqualTo(queue.getId());
    assertThat(confirmation.getUserId()).isEqualTo(other);
    assertThat(confirmation.getAnswer()).isEqualTo(ConfirmationAnswer.NO);
    assertThat(confirmation.getAnsweredAt()).isEqualTo(NOW);
    assertThat(confirmation.isLocationVerified()).isTrue();
  }

  @Test
  void refusesAnAnswerThatCannotCount() {
    Event event = event(EventStatus.ONGOING);
    Report queue = submit(event, QUEUE, new ReportDetail(null, "Porta C", 15), NEAR);
    UUID other = UUID.randomUUID();
    ConfirmationAnswer yes = ConfirmationAnswer.YES;

    refused(() -> queue.confirm(event, REPORTER, true, false, yes, NEAR, NOW), "OWN_REPORT");
    refused(() -> queue.confirm(event, other, false, false, yes, NEAR, NOW), "NOT_ASKED");
    refused(() -> queue.confirm(event, other, true, true, yes, NEAR, NOW), "ALREADY_ANSWERED");
    refused(() -> queue.confirm(event, other, true, false, yes, null, NOW), "LOCATION_REQUIRED");
    refused(() -> queue.confirm(event, other, true, false, yes, FAR, NOW), "NOT_AT_VENUE");
    refused(
        () -> queue.confirm(event(EventStatus.ENDED), other, true, false, yes, NEAR, NOW),
        "EVENT_CLOSED");
  }

  @Test
  void acceptsAPersonalCategoryWithoutLocationFromAnywhere() {
    assertThat(submit(event(EventStatus.ONGOING), LOST, NOTHING, null).isLocationVerified())
        .isFalse();
    assertThat(submit(event(EventStatus.ONGOING), LOST, NOTHING, FAR).isLocationVerified())
        .isFalse();
  }

  @Test
  void needsTheLocationNearTheVenueForOtherCategories() {
    Event event = event(EventStatus.ONGOING);

    refused(() -> submit(event, PROBLEM, NOTHING, null), "LOCATION_REQUIRED");
    assertThatThrownBy(() -> submit(event, PROBLEM, NOTHING, FAR))
        .isInstanceOfSatisfying(
            NotAllowedException.class, e -> assertThat(e.getCode()).isEqualTo("NOT_AT_VENUE"));
  }

  @Test
  void asksTheCrowdLevelForACrowdReport() {
    Event event = event(EventStatus.ONGOING);

    refused(() -> submit(event, CROWD, NOTHING, NEAR), "CROWD_LEVEL_REQUIRED");
    Report report = submit(event, CROWD, new ReportDetail(CrowdLevel.FULL, null, null), NEAR);
    assertThat(report.getDetail().crowdLevel()).isEqualTo(CrowdLevel.FULL);
  }

  @Test
  void asksOneOfTheEventsQueuePointsForAQueueReport() {
    Event event = event(EventStatus.ONGOING);

    refused(() -> submit(event, QUEUE, NOTHING, NEAR), "QUEUE_POINT_REQUIRED");
    refused(
        () -> submit(event, QUEUE, new ReportDetail(null, "Porta Z", null), NEAR),
        "QUEUE_POINT_UNKNOWN");
    Report report = submit(event, QUEUE, new ReportDetail(null, " Porta C ", 30), NEAR);
    assertThat(report.getDetail().queuePoint()).isEqualTo("Porta C");
    assertThat(report.getDetail().waitMinutes()).isEqualTo(30);
  }

  @Test
  void refusesADetailOfAnotherCategory() {
    Event event = event(EventStatus.ONGOING);

    refused(
        () -> submit(event, PROBLEM, new ReportDetail(CrowdLevel.LOW, null, null), NEAR),
        "DETAIL_NOT_APPLICABLE");
    refused(
        () -> submit(event, LOST, new ReportDetail(null, "Porta C", null), null),
        "DETAIL_NOT_APPLICABLE");
  }

  @Test
  void refusesAWaitOutOfRangeAndADescriptionTooLong() {
    refused(() -> new ReportDetail(null, "Porta C", 601), "WAIT_MINUTES_INVALID");
    refused(() -> new ReportDetail(null, "Porta C", -1), "WAIT_MINUTES_INVALID");
    refused(() -> ReportDescription.ofNullable("x".repeat(501)), "DESCRIPTION_TOO_LONG");
    assertThat(ReportDescription.ofNullable("  ")).isNull();
    assertThat(ReportDescription.ofNullable(" Perdi a carteira ").text())
        .isEqualTo("Perdi a carteira");
  }

  @Test
  void takesNoReportAtACancelledOrEndedEvent() {
    for (EventStatus status : List.of(EventStatus.CANCELLED, EventStatus.ENDED)) {
      assertThatThrownBy(() -> submit(event(status), LOST, NOTHING, null))
          .isInstanceOfSatisfying(
              ConflictException.class, e -> assertThat(e.getCode()).isEqualTo("EVENT_CLOSED"));
    }
  }

  @Test
  void showsThePhotoOnlyToItsReporterAndTheEventsOrganization() {
    Event event = event(EventStatus.ONGOING);
    Report report = submit(event, LOST, NOTHING, null);

    report.checkPhotoCanBeSeenBy(user(REPORTER, null, Role.PARTICIPANT, true), event);
    report.checkPhotoCanBeSeenBy(
        user(UUID.randomUUID(), ORGANIZATION, Role.ORGANIZATION_MEMBER, true), event);
    for (User other :
        List.of(
            user(UUID.randomUUID(), null, Role.PARTICIPANT, true),
            user(UUID.randomUUID(), UUID.randomUUID(), Role.ORGANIZATION_MEMBER, true),
            user(UUID.randomUUID(), ORGANIZATION, Role.ORGANIZATION_MEMBER, false),
            user(UUID.randomUUID(), null, Role.ADMINISTRATOR, true))) {
      assertThatThrownBy(() -> report.checkPhotoCanBeSeenBy(other, event))
          .isInstanceOfSatisfying(
              NotFoundException.class,
              e -> assertThat(e.getCode()).isEqualTo("REPORT_PHOTO_NOT_FOUND"));
    }
  }

  @Test
  void attachesAPhotoWithoutItsMetadataToTheReport() {
    Report report = submit(event(EventStatus.ONGOING), LOST, NOTHING, null);
    byte[] webp = {
      'R', 'I', 'F', 'F', 18, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', 'L', 5, 0, 0, 0, 0x2F, 0,
      0, 0, 0, 0
    };

    ReportPhoto photo = ReportPhoto.attach(report, webp);

    assertThat(photo.getReportId()).isEqualTo(report.getId());
    assertThat(photo.getImage().mediaType()).isEqualTo("image/webp");
    refused(() -> ReportPhoto.attach(report, new byte[] {1, 2}), "IMAGE_TYPE_NOT_ACCEPTED");
  }

  @Test
  void raisesTheConfidenceWithYesAnswersAndLowersItWithNoAnswers() {
    Event event = event(EventStatus.ONGOING);
    Report report = submit(event, QUEUE, new ReportDetail(null, "Porta C", 15), NEAR);
    Instant later = NOW.plusSeconds(60);

    assertThat(
            report.rescore(ConfidenceRules.DEFAULT, new ConfirmationTally(4, 0, later), 8, later))
        .isTrue();
    assertThat(report.getConfidence().level()).isEqualTo(ConfidenceLevel.MEDIUM);
    assertThat(report.getConfidence().score()).isEqualTo(0.5);

    assertThat(
            report.rescore(ConfidenceRules.DEFAULT, new ConfirmationTally(8, 0, later), 8, later))
        .isTrue();
    assertThat(report.getConfidence().level()).isEqualTo(ConfidenceLevel.HIGH);

    assertThat(
            report.rescore(ConfidenceRules.DEFAULT, new ConfirmationTally(8, 6, later), 8, later))
        .isTrue();
    assertThat(report.getConfidence().level()).isEqualTo(ConfidenceLevel.LOW);
    assertThat(
            report.rescore(ConfidenceRules.DEFAULT, new ConfirmationTally(1, 5, later), 8, later))
        .isFalse();
    assertThat(report.getConfidence().score()).isZero();
  }

  @Test
  void lowersTheConfidenceAsTimePassesAfterTheLastAnswer() {
    Report report =
        submit(event(EventStatus.ONGOING), QUEUE, new ReportDetail(null, "Porta C", 15), NEAR);
    Instant answered = NOW.plusSeconds(60);
    ConfirmationTally tally = new ConfirmationTally(8, 0, answered);
    report.rescore(ConfidenceRules.DEFAULT, tally, 8, answered);

    assertThat(report.rescore(ConfidenceRules.DEFAULT, tally, 8, answered.plusSeconds(20 * 60)))
        .isTrue();
    assertThat(report.getConfidence().level()).isEqualTo(ConfidenceLevel.MEDIUM);
    assertThat(report.rescore(ConfidenceRules.DEFAULT, tally, 8, answered.plusSeconds(50 * 60)))
        .isTrue();
    assertThat(report.getConfidence().level()).isEqualTo(ConfidenceLevel.LOW);
  }

  @Test
  void staysLowWhenNobodyAnswered() {
    Report report =
        submit(event(EventStatus.ONGOING), QUEUE, new ReportDetail(null, "Porta C", 15), NEAR);

    assertThat(
            report.rescore(
                ConfidenceRules.DEFAULT,
                new ConfirmationTally(0, 0, null),
                8,
                NOW.plusSeconds(600)))
        .isFalse();
    assertThat(report.getConfidence().level()).isEqualTo(ConfidenceLevel.LOW);
  }

  @Test
  void showsTheConfidenceOnlyWhenTheCategoryIsConfirmedAtTheEvent() {
    Event event = event(EventStatus.ONGOING);
    ReportDetail queue = new ReportDetail(null, "Porta C", 20);

    assertThat(submit(event, QUEUE, queue, NEAR).confidenceLevelAt(event))
        .isEqualTo(ConfidenceLevel.LOW);
    assertThat(submit(event, PROBLEM, NOTHING, NEAR).confidenceLevelAt(event)).isNull();
    assertThat(submit(event, LOST, NOTHING, null).confidenceLevelAt(event)).isNull();
  }

  @Test
  void isMarkedHelpfulWithWhatItLedTo() {
    Incident open = incident(IncidentStatus.ACKNOWLEDGED);
    Incident resolved = incident(IncidentStatus.RESOLVED);

    Recognition helpful = grouped(null).markHelpful(null, null, false, NOW);
    assertThat(helpful.getImpact()).isEqualTo(RecognitionImpact.HELPFUL);
    assertThat(helpful.getReachedUsers()).isNull();
    assertThat(helpful.getGrantedAt()).isEqualTo(NOW);

    Recognition alert = grouped(open).markHelpful(open, 1240, false, NOW);
    assertThat(alert.getImpact()).isEqualTo(RecognitionImpact.ALERT_SENT);
    assertThat(alert.getReachedUsers()).isEqualTo(1240);

    assertThat(grouped(open).markHelpful(open, 0, false, NOW).getImpact())
        .isEqualTo(RecognitionImpact.HELPFUL);
    // A resolved incident is the strongest outcome, and the alert's reach is kept with it.
    Report report = grouped(resolved);
    Recognition solved = report.markHelpful(resolved, 30, false, NOW);
    assertThat(solved.getImpact()).isEqualTo(RecognitionImpact.INCIDENT_RESOLVED);
    assertThat(solved.getReachedUsers()).isEqualTo(30);
    assertThat(solved.getReportId()).isEqualTo(report.getId());
  }

  @Test
  void isMarkedHelpfulOnce() {
    refused(() -> grouped(null).markHelpful(null, null, true, NOW), "ALREADY_RECOGNIZED");
    assertThatThrownBy(
            () -> grouped(null).markHelpful(incident(IncidentStatus.OPEN), null, false, NOW))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void isConfirmedWhenItsCategoryIsConfirmedAndTheConfidenceIsHigh() {
    Event event = event(EventStatus.ONGOING);

    assertThat(stored("QUEUE_LENGTH", ConfidenceLevel.HIGH).isConfirmedAt(event)).isTrue();
    assertThat(stored("QUEUE_LENGTH", ConfidenceLevel.MEDIUM).isConfirmedAt(event)).isFalse();
    assertThat(stored("ON_SITE_PROBLEM", ConfidenceLevel.HIGH).isConfirmedAt(event)).isFalse();
  }

  private static void refused(Runnable action, String code) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            DomainException.class, e -> assertThat(e.getCode()).isEqualTo(code));
  }

  private static Report submit(
      Event event, ReportCategory category, ReportDetail detail, Coordinates location) {
    return Report.submit(event, category, REPORTER, detail, null, location, NOW);
  }

  private static Incident incident(IncidentStatus status) {
    return Incident.restore(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "Fila longa",
        status,
        GroupingMethod.MANUAL_SPLIT,
        NOW,
        status == IncidentStatus.RESOLVED ? NOW : null);
  }

  private static Report grouped(Incident incident) {
    return Report.restore(
        UUID.randomUUID(),
        UUID.randomUUID(),
        REPORTER,
        "ON_SITE_PROBLEM",
        NOTHING,
        null,
        NOW,
        true,
        new Confidence(0, ConfidenceLevel.LOW, NOW),
        incident == null ? null : incident.getId());
  }

  private static Report stored(String category, ConfidenceLevel level) {
    return Report.restore(
        UUID.randomUUID(),
        UUID.randomUUID(),
        REPORTER,
        category,
        category.equals("QUEUE_LENGTH") ? new ReportDetail(null, "Porta C", 10) : NOTHING,
        null,
        NOW,
        true,
        new Confidence(level == ConfidenceLevel.HIGH ? 0.9 : 0.5, level, NOW),
        null);
  }

  private static User user(UUID id, UUID organization, Role role, boolean active) {
    return User.restore(id, organization, role, active);
  }

  private static Event event(EventStatus status) {
    return Event.restore(
        UUID.randomUUID(),
        ORGANIZATION,
        new EventProfile("Festival", "Música no parque."),
        new Admission(EventType.PUBLIC, new EventCode("MARGENS26")),
        new EventState(
            status,
            new Schedule(NOW.minusSeconds(3600), null, NOW.plusSeconds(3600)),
            new Venue("Parque", "Rua do Parque", VENUE)),
        new District("Porto"),
        new Capacity(1000),
        QueuePoints.named(List.of("Porta C")),
        new ConfirmationSettings(Set.of("QUEUE_LENGTH"), ConfirmationRules.DEFAULT),
        null);
  }

  @Test
  void forgetsItsReporterButKeepsWhatTheySaw() {
    Report report = written(PROBLEM);

    report.anonymize(PROBLEM);

    assertThat(report.getReporterId()).isNull();
    assertThat(report.getDescription().text()).isEqualTo("Liga para o 912345678.");
    assertThat(report.getReportedAt()).isEqualTo(NOW);
  }

  @Test
  void forgetsTheTextOfAPersonalCategoryToo() {
    Report report = written(LOST);

    report.anonymize(LOST);

    assertThat(report.getReporterId()).isNull();
    assertThat(report.getDescription()).isNull();
  }

  @Test
  void isAnonymizedOnlyWithItsOwnCategory() {
    Report report = written(LOST);

    assertThatThrownBy(() -> report.anonymize(PROBLEM))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(report.getReporterId()).isEqualTo(REPORTER);
  }

  private static Report written(ReportCategory category) {
    return Report.submit(
        event(EventStatus.ONGOING),
        category,
        REPORTER,
        NOTHING,
        ReportDescription.ofNullable("Liga para o 912345678."),
        NEAR,
        NOW);
  }
}
