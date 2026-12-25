package com.crowded.core.event.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import com.crowded.core.shared.domain.exception.ConflictException;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The facts an AI alert draft is written from, and the only answer of the AI that is kept. */
class AlertDraftTest {

  private static final Instant NOW = Instant.parse("2026-11-20T21:00:00Z");
  private static final FreshnessPolicy FRESHNESS =
      new FreshnessPolicy(
          Map.of(
              InformationKind.CROWD, Duration.ofMinutes(30),
              InformationKind.QUEUE, Duration.ofMinutes(20),
              InformationKind.ESTIMATE, Duration.ofMinutes(20),
              InformationKind.WEATHER, Duration.ofHours(6)));
  private static final AlertFacts NO_FACTS = new AlertFacts(null, List.of(), List.of());
  private static final List<OpenIncident> INCIDENTS =
      List.of(new OpenIncident("Entrada Sul muito lotada", NOW.minusSeconds(600)));

  @Test
  void givesTheCurrentCrowdLevelQueueTimesAndOpenIncidents() {
    Event event = event(EventStatus.ONGOING);
    event.publishCrowdLevel(CrowdLevel.HIGH, null, organization(NOW.minusSeconds(60)));
    event.publishQueueTimes(
        List.of(new QueueWait("Porta B", 15), new QueueWait("Porta C", 5)),
        organization(NOW.minusSeconds(120)));

    AlertFacts facts = event.factsForAlert(INCIDENTS, FRESHNESS, NOW);

    assertThat(facts.crowd().level()).isEqualTo(CrowdLevel.HIGH);
    assertThat(facts.queues())
        .extracting(QueuePoint::name, point -> point.time().waitMinutes())
        .containsExactly(tuple("Porta B", 15), tuple("Porta C", 5));
    assertThat(facts.openIncidents()).isEqualTo(INCIDENTS);
  }

  @Test
  void leavesOutWhatIsOutOfDateSoADraftCannotPresentItAsCurrent() {
    Event event = event(EventStatus.ONGOING);
    event.publishCrowdLevel(CrowdLevel.FULL, null, organization(NOW.minus(Duration.ofMinutes(30))));
    event.publishQueueTimes(
        List.of(new QueueWait("Porta B", 40)), organization(NOW.minus(Duration.ofMinutes(20))));
    event.publishQueueTimes(
        List.of(new QueueWait("Porta C", 5)), organization(NOW.minus(Duration.ofMinutes(19))));

    AlertFacts facts = event.factsForAlert(List.of(), FRESHNESS, NOW);

    assertThat(facts.crowd()).isNull();
    assertThat(facts.queues()).extracting(QueuePoint::name).containsExactly("Porta C");
    assertThat(facts.openIncidents()).isEmpty();
  }

  @ParameterizedTest
  @EnumSource(
      value = EventStatus.class,
      names = {"CANCELLED", "ENDED"})
  void givesNoFactsForAnEventThatIsOver(EventStatus status) {
    assertThatThrownBy(() -> event(status).factsForAlert(INCIDENTS, FRESHNESS, NOW))
        .isInstanceOf(ConflictException.class)
        .hasFieldOrPropertyWithValue("code", "EVENT_CLOSED");
  }

  @Test
  void keepsAnAnswerWithOnlyAMessageStripped() {
    assertThat(
            AlertDraft.fromProviderFields(
                Map.of("message", "  A Porta B está fechada. Usem a Porta C.\n"), NO_FACTS))
        .contains(new AlertDraft("A Porta B está fechada. Usem a Porta C.", NO_FACTS));
  }

  @Test
  void discardsAnAnswerOutsideTheSchema() {
    Map<String, Object> withNull = new HashMap<>();
    withNull.put("message", null);

    assertThat(AlertDraft.fromProviderFields(null, NO_FACTS)).isEmpty();
    assertThat(AlertDraft.fromProviderFields(Map.of(), NO_FACTS)).isEmpty();
    assertThat(AlertDraft.fromProviderFields(withNull, NO_FACTS)).isEmpty();
    assertThat(AlertDraft.fromProviderFields(Map.of("message", 42), NO_FACTS)).isEmpty();
    assertThat(AlertDraft.fromProviderFields(Map.of("message", " \n"), NO_FACTS)).isEmpty();
    assertThat(
            AlertDraft.fromProviderFields(
                Map.of("message", "a".repeat(AlertMessage.MAX_LENGTH + 1)), NO_FACTS))
        .isEmpty();
    assertThat(
            AlertDraft.fromProviderFields(
                Map.of("message", "Evacuem.", "action", "send_alert"), NO_FACTS))
        .isEmpty();
  }

  private static Provenance organization(Instant at) {
    return Provenance.organization("Ribeira Live", at);
  }

  private static Event event(EventStatus status) {
    Event event =
        StoredEvents.restore(
            UUID.randomUUID(),
            UUID.randomUUID(),
            new EventState(
                status,
                new Schedule(NOW.minusSeconds(3600), null, NOW.plusSeconds(7200)),
                new Venue("Coliseu", "Porto", null)));
    if (status == EventStatus.ONGOING) {
      event.defineQueuePoints(QueuePoints.named(List.of("Porta B", "Porta C")));
    }
    return event;
  }
}
