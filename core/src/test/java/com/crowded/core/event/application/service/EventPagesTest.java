package com.crowded.core.event.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.crowded.core.connection.domain.model.ActiveAlert;
import com.crowded.core.connection.domain.repository.ActiveAlertRepository;
import com.crowded.core.event.application.dto.EventPage;
import com.crowded.core.event.application.dto.WeatherWarningView;
import com.crowded.core.event.domain.model.ChangeType;
import com.crowded.core.event.domain.model.Coordinates;
import com.crowded.core.event.domain.model.CrowdLevel;
import com.crowded.core.event.domain.model.Event;
import com.crowded.core.event.domain.model.EventChange;
import com.crowded.core.event.domain.model.EventState;
import com.crowded.core.event.domain.model.EventStatus;
import com.crowded.core.event.domain.model.EventType;
import com.crowded.core.event.domain.model.EventWeather;
import com.crowded.core.event.domain.model.ParticipantEstimate;
import com.crowded.core.event.domain.model.Provenance;
import com.crowded.core.event.domain.model.RequestedChange;
import com.crowded.core.event.domain.model.Schedule;
import com.crowded.core.event.domain.model.Severity;
import com.crowded.core.event.domain.model.StoredEvents;
import com.crowded.core.event.domain.model.Venue;
import com.crowded.core.event.domain.model.WarningLevel;
import com.crowded.core.event.domain.model.WeatherForecast;
import com.crowded.core.event.domain.model.WeatherWarning;
import com.crowded.core.event.domain.repository.EventChangeRepository;
import com.crowded.core.event.domain.repository.EventImageRepository;
import com.crowded.core.event.domain.repository.EventRepository;
import com.crowded.core.event.domain.repository.EventWeatherRepository;
import com.crowded.core.event.domain.repository.ParticipantEstimateRepository;
import com.crowded.core.organization.domain.model.Organization;
import com.crowded.core.organization.domain.repository.OrganizationRepository;
import com.crowded.core.report.domain.model.ConfidenceLevel;
import com.crowded.core.shared.domain.exception.NotFoundException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EventPagesTest {

  private static final Instant NOW = Instant.parse("2026-11-10T10:00:00Z");
  private static final Instant START = Instant.parse("2026-11-20T20:00:00Z");
  private static final Organization RIBEIRA =
      Organization.restore(UUID.randomUUID(), "Ribeira Live", UUID.randomUUID(), NOW);

  private final EventRepository events = mock(EventRepository.class);
  private final EventChangeRepository changes = mock(EventChangeRepository.class);
  private final OrganizationRepository organizations = mock(OrganizationRepository.class);
  private final ActiveAlertRepository alerts = mock(ActiveAlertRepository.class);
  private final EventWeatherRepository weathers = mock(EventWeatherRepository.class);
  private final EventImageRepository images = mock(EventImageRepository.class);
  private final ParticipantEstimateRepository estimates = mock(ParticipantEstimateRepository.class);
  private final EventPages pages =
      new EventPages(events, changes, organizations, alerts, weathers, images, estimates);
  private Event event;

  @BeforeEach
  void givenAnEventOfItsOrganization() {
    event =
        StoredEvents.restore(
            UUID.randomUUID(),
            RIBEIRA.getId(),
            new EventState(
                EventStatus.SCHEDULED,
                new Schedule(START, START.minusSeconds(3600), null),
                new Venue("Coliseu", "Rua de Passos Manuel 137", new Coordinates(41.146, -8.606))));
    when(events.findById(event.getId())).thenReturn(Optional.of(event));
    when(organizations.findById(RIBEIRA.getId())).thenReturn(Optional.of(RIBEIRA));
    when(weathers.findByEvent(event.getId())).thenReturn(EventWeather.none(event.getId()));
  }

  @Test
  void buildsThePageFromTheEventItsOrganizationAndItsLatestChange() {
    EventChange cancellation =
        event
            .publishChange(
                new RequestedChange(ChangeType.CANCELLATION, null, false, "No site", null),
                Provenance.organization(RIBEIRA.getName(), NOW),
                NOW)
            .orElseThrow();
    when(changes.findLatest(event.getId())).thenReturn(Optional.of(cancellation));

    EventPage page = pages.current(event.getId());

    assertThat(page.id()).isEqualTo(event.getId());
    assertThat(page.name()).isEqualTo("Concerto");
    assertThat(page.type()).isEqualTo(EventType.TICKETED);
    assertThat(page.status()).isEqualTo(EventStatus.CANCELLED);
    assertThat(page.startDateTime()).isEqualTo(START);
    assertThat(page.doorsOpenAt()).isEqualTo(START.minusSeconds(3600));
    assertThat(page.endDateTime()).isNull();
    assertThat(page.venueName()).isEqualTo("Coliseu");
    assertThat(page.district()).isEqualTo("Porto");
    assertThat(page.latitude()).isEqualTo(41.146);
    assertThat(page.organizationName()).isEqualTo("Ribeira Live");
    assertThat(page.latestChange().id()).isEqualTo(cancellation.getId());
    assertThat(page.latestChange().provenance().sourceName()).isEqualTo("Ribeira Live");
    assertThat(page.latestChange().newValue()).containsEntry("status", "CANCELLED");
  }

  @Test
  void showsTheEstimatesOfCategoriesThatAskForConfirmationsAndNoOtherOnes() {
    ParticipantEstimate crowd =
        new ParticipantEstimate(
            "CROWD_LEVEL", CrowdLevel.HIGH, null, null, NOW, 5, 1, NOW, ConfidenceLevel.MEDIUM);
    ParticipantEstimate lost =
        new ParticipantEstimate(
            "LOST_AND_FOUND", null, null, null, NOW, 5, 0, NOW, ConfidenceLevel.HIGH);
    when(estimates.findByEvent(event.getId())).thenReturn(List.of(crowd, lost));

    assertThat(pages.current(event.getId()).estimates()).containsExactly(crowd);
  }

  @Test
  void hasNoEstimatesWhenNothingWasConfirmed() {
    assertThat(pages.current(event.getId()).estimates()).isEmpty();
  }

  @Test
  void saysWhenTheEventsImageWasUploadedAndNothingWhenItHasNone() {
    when(images.findUpdatedAt(List.of(event.getId()))).thenReturn(Map.of(event.getId(), NOW));

    assertThat(pages.current(event.getId()).imageUpdatedAt()).isEqualTo(NOW);

    when(images.findUpdatedAt(List.of(event.getId()))).thenReturn(Map.of());
    assertThat(pages.current(event.getId()).imageUpdatedAt()).isNull();
  }

  @Test
  void hasNoLatestChangeWhenTheEventHasNone() {
    when(changes.findLatest(event.getId())).thenReturn(Optional.empty());

    assertThat(pages.current(event.getId()).latestChange()).isNull();
  }

  @Test
  void showsTheEventsActiveAlertsAndNoneWhenItHasNone() {
    ActiveAlert closure =
        new ActiveAlert(
            UUID.randomUUID(),
            "ENTRANCE_CLOSURE",
            Severity.CRITICAL,
            "Usem a Porta B.",
            NOW,
            "Ribeira Live");
    when(alerts.findByEvents(List.of(event.getId())))
        .thenReturn(Map.of(event.getId(), List.of(closure)))
        .thenReturn(Map.of());

    assertThat(pages.current(event.getId()).activeAlerts()).containsExactly(closure);
    assertThat(pages.current(event.getId()).activeAlerts()).isEmpty();
  }

  @Test
  void showsIpmasForecastAndWarningsTheMostSevereFirst() {
    WeatherForecast day =
        new WeatherForecast(
            LocalDate.parse("2026-11-20"), "Chuvisco", 9, 14, 80, Provenance.ipma(NOW));
    WeatherWarning yellow = warning(WarningLevel.YELLOW);
    WeatherWarning red = warning(WarningLevel.RED);
    when(weathers.findByEvent(event.getId()))
        .thenReturn(EventWeather.restore(event.getId(), List.of(day), List.of(yellow, red)));

    EventPage page = pages.current(event.getId());

    assertThat(page.forecast()).containsExactly(day);
    assertThat(page.warnings())
        .containsExactly(WeatherWarningView.of(red), WeatherWarningView.of(yellow));
    assertThat(page.warnings().getFirst().severity()).isEqualTo(Severity.CRITICAL);
  }

  private WeatherWarning warning(WarningLevel level) {
    return WeatherWarning.restore(
        UUID.randomUUID(),
        event.getId(),
        "Vento",
        START,
        START.plusSeconds(3600),
        level,
        null,
        null,
        Provenance.ipma(NOW));
  }

  @Test
  void refusesAnEventThatDoesNotExist() {
    assertThatThrownBy(() -> pages.current(UUID.randomUUID()))
        .isInstanceOfSatisfying(
            NotFoundException.class, e -> assertThat(e.getCode()).isEqualTo("EVENT_NOT_FOUND"));
  }
}
