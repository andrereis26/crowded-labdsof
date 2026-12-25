package com.crowded.core.event.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.crowded.core.shared.domain.exception.ConflictException;
import com.crowded.core.shared.domain.exception.RuleViolationException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The crowd level an organization publishes on its event. */
class EventCrowdTest {

  private static final Instant NOW = Instant.parse("2026-11-20T21:00:00Z");
  private static final Provenance RIBEIRA = Provenance.organization("Ribeira Live", NOW);

  @Test
  void anEventStartsWithoutACrowdLevel() {
    assertThat(event(EventStatus.ONGOING).getCrowd()).isNull();
  }

  @Test
  void publishesTheLevelWithItsSource() {
    Event event = event(EventStatus.ONGOING);

    event.publishCrowdLevel(CrowdLevel.HIGH, null, RIBEIRA);

    assertThat(event.getCrowd()).isEqualTo(new CrowdStatus(CrowdLevel.HIGH, null, RIBEIRA));
  }

  @Test
  void theSameLevelAgainTellsItIsStillCurrent() {
    Event event = event(EventStatus.ONGOING);
    event.publishCrowdLevel(CrowdLevel.FULL, null, RIBEIRA);
    Provenance later = Provenance.organization("Ribeira Live", NOW.plusSeconds(600));

    event.publishCrowdLevel(CrowdLevel.FULL, null, later);

    assertThat(event.getCrowd().provenance()).isEqualTo(later);
  }

  @ParameterizedTest
  @EnumSource(
      value = EventStatus.class,
      names = {"CANCELLED", "ENDED"})
  void refusesALevelForAnEventThatIsOver(EventStatus status) {
    Event event = event(status);

    assertThatThrownBy(() -> event.publishCrowdLevel(CrowdLevel.LOW, null, RIBEIRA))
        .isInstanceOf(ConflictException.class)
        .hasFieldOrPropertyWithValue("code", "EVENT_CLOSED");
    assertThat(event.getCrowd()).isNull();
  }

  @Test
  void refusesAMissingLevel() {
    Event event = event(EventStatus.ONGOING);

    assertThatThrownBy(() -> event.publishCrowdLevel(null, null, RIBEIRA))
        .isInstanceOf(RuleViolationException.class)
        .hasFieldOrPropertyWithValue("code", "CROWD_LEVEL_REQUIRED");
  }

  @Test
  void keepsHowManyPeopleWereCountedUntilALevelComesWithoutThem() {
    Event event = event(EventStatus.ONGOING);

    event.publishCrowdLevel(CrowdLevel.HIGH, 11_200, RIBEIRA);
    assertThat(event.getCrowd().headCount()).isEqualTo(11_200);

    event.publishCrowdLevel(CrowdLevel.FULL, null, RIBEIRA);
    assertThat(event.getCrowd().headCount()).isNull();
  }

  @ParameterizedTest
  @ValueSource(ints = {-1, 1_000_001})
  void refusesAnImpossibleHeadCount(int headCount) {
    Event event = event(EventStatus.ONGOING);

    assertThatThrownBy(() -> event.publishCrowdLevel(CrowdLevel.HIGH, headCount, RIBEIRA))
        .isInstanceOf(RuleViolationException.class)
        .hasFieldOrPropertyWithValue("code", "HEAD_COUNT_OUT_OF_RANGE");
    assertThat(event.getCrowd()).isNull();
  }

  private static Event event(EventStatus status) {
    return StoredEvents.restore(
        UUID.randomUUID(),
        UUID.randomUUID(),
        new EventState(
            status,
            new Schedule(NOW.minusSeconds(3600), null, NOW.plusSeconds(7200)),
            new Venue("Coliseu", "Porto", null)));
  }
}
