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
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReportTest {

  private static final Instant NOW = Instant.parse("2026-12-12T20:00:00Z");
  private static final UUID ORGANIZATION = UUID.randomUUID();
  private static final UUID REPORTER = UUID.randomUUID();
  private static final ReportCategory CROWD = new ReportCategory("CROWD_LEVEL", false, true);
  private static final ReportCategory QUEUE = new ReportCategory("QUEUE_LENGTH", false, true);
  private static final ReportCategory LOST = new ReportCategory("LOST_AND_FOUND", true, false);
  private static final ReportCategory PROBLEM = new ReportCategory("ON_SITE_PROBLEM", false, true);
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

  private static void refused(Runnable action, String code) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            DomainException.class, e -> assertThat(e.getCode()).isEqualTo(code));
  }

  private static Report submit(
      Event event, ReportCategory category, ReportDetail detail, Coordinates location) {
    return Report.submit(event, category, REPORTER, detail, null, location, NOW);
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
}
