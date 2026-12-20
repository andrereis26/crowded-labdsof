package com.crowded.core.event.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.crowded.core.event.application.dto.EventPage;
import com.crowded.core.event.domain.model.EventStatus;
import com.crowded.core.event.domain.model.EventType;
import com.crowded.core.event.domain.repository.AccessEnds;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LiveEventPagesTest {

  private static final UUID EVENT = UUID.randomUUID();
  private static final UUID USER = UUID.randomUUID();
  private static final EventPage PAGE =
      new EventPage(
          EVENT,
          "Concerto",
          "Um concerto.",
          EventType.PUBLIC,
          EventStatus.POSTPONED,
          Instant.parse("2026-11-21T20:00:00Z"),
          null,
          null,
          "Coliseu",
          "Porto",
          "Porto",
          null,
          null,
          UUID.randomUUID(),
          "Ribeira Live",
          null,
          null,
          List.of(),
          List.of(),
          List.of(),
          List.of(),
          null,
          List.of(),
          500,
          List.of());

  private final EventPages pages = mock(EventPages.class);
  private final AccessEnds accessEnds = mock(AccessEnds.class);
  private final LiveEventPages live = new LiveEventPages(pages, accessEnds);

  @Test
  void sendsTheNewPageToEveryStreamOfTheEventUntilItCloses() {
    when(pages.current(EVENT)).thenReturn(PAGE);
    List<EventPage> first = new ArrayList<>();
    List<EventPage> second = new ArrayList<>();
    Runnable closeFirst = live.subscribe(EVENT, USER, first::add, () -> {});
    live.subscribe(EVENT, USER, second::add, () -> {});

    live.deliver(EVENT);
    closeFirst.run();
    closeFirst.run();
    live.deliver(EVENT);

    assertThat(first).containsExactly(PAGE);
    assertThat(second).containsExactly(PAGE, PAGE);
  }

  @Test
  void dropsAStreamThatFailsAndKeepsTheOthers() {
    when(pages.current(EVENT)).thenReturn(PAGE);
    List<EventPage> healthy = new ArrayList<>();
    live.subscribe(
        EVENT,
        USER,
        page -> {
          throw new IllegalStateException("closed");
        },
        () -> {});
    live.subscribe(EVENT, USER, healthy::add, () -> {});

    live.deliver(EVENT);
    live.deliver(EVENT);

    assertThat(healthy).hasSize(2);
  }

  @Test
  void readsNothingForAnEventWithoutStreamsHere() {
    Runnable close = live.subscribe(EVENT, USER, page -> {}, () -> {});
    close.run();

    live.deliver(EVENT);
    live.deliver(UUID.randomUUID());

    verifyNoInteractions(pages);
  }

  @Test
  void endsOnlyTheStreamsOfTheParticipantWhoLostAccess() {
    UUID other = UUID.randomUUID();
    List<String> ended = new ArrayList<>();
    live.subscribe(EVENT, USER, page -> {}, () -> ended.add("first of the participant"));
    live.subscribe(EVENT, USER, page -> {}, () -> ended.add("second of the participant"));
    live.subscribe(EVENT, other, page -> {}, () -> ended.add("another participant"));
    UUID otherEvent = UUID.randomUUID();
    live.subscribe(otherEvent, USER, page -> {}, () -> ended.add("another event"));

    live.closeStreamsOf(USER, EVENT);

    assertThat(ended)
        .containsExactlyInAnyOrder("first of the participant", "second of the participant");
  }

  @Test
  void stopsDeliveringToAStreamThatWasEnded() {
    when(pages.current(EVENT)).thenReturn(PAGE);
    List<EventPage> received = new ArrayList<>();
    live.subscribe(EVENT, USER, received::add, () -> {});

    live.closeStreamsOf(USER, EVENT);
    live.deliver(EVENT);

    assertThat(received).isEmpty();
  }

  @Test
  void doesNothingWhenTheParticipantHasNoStreamHere() {
    live.closeStreamsOf(USER, EVENT);
  }

  @Test
  void announcesTheEndOfAccessToEveryInstance() {
    live.endAccess(USER, EVENT);

    verify(accessEnds).announce(USER, EVENT);
  }
}
