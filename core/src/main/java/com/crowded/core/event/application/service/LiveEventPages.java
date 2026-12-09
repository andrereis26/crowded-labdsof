package com.crowded.core.event.application.service;

import com.crowded.core.event.application.dto.EventPage;
import com.crowded.core.event.domain.repository.AccessEnds;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The live streams of event pages open on this instance, the delivery of a changed page to them
 * (ADR 0007) and the end of a participant's streams when their access ends. Who may open a stream
 * is checked when it opens.
 */
@Service
public class LiveEventPages {

  private static final Logger log = LoggerFactory.getLogger(LiveEventPages.class);

  /** A stream: who reads it, where the page goes and how to end it. */
  private record Stream(UUID userId, Consumer<EventPage> listener, Runnable end) {}

  private final EventPages pages;
  private final AccessEnds accessEnds;
  private final Map<UUID, List<Stream>> streams = new ConcurrentHashMap<>();

  LiveEventPages(EventPages pages, AccessEnds accessEnds) {
    this.pages = pages;
    this.accessEnds = accessEnds;
  }

  /**
   * Sends the event's page to {@code listener} each time it changes, until the returned action
   * runs. A listener that throws is removed. {@code end} closes the stream when the participant
   * loses access to the event.
   *
   * @return closes the subscription; running it again does nothing
   */
  public Runnable subscribe(UUID eventId, UUID userId, Consumer<EventPage> listener, Runnable end) {
    Stream stream = new Stream(userId, listener, end);
    streams.compute(
        eventId,
        (id, open) -> {
          List<Stream> list = open == null ? new CopyOnWriteArrayList<>() : open;
          list.add(stream);
          return list;
        });
    return () -> unsubscribe(eventId, stream);
  }

  /** Sends the event's current page to its streams on this instance, if it has any. */
  public void deliver(UUID eventId) {
    List<Stream> open = streams.get(eventId);
    if (open == null || open.isEmpty()) {
      return;
    }
    EventPage page = pages.current(eventId);
    int sent = 0;
    for (Stream stream : open) {
      try {
        stream.listener().accept(page);
        sent++;
      } catch (RuntimeException e) {
        log.debug("Stream of event {} closed: {}", eventId, e.toString());
        unsubscribe(eventId, stream);
      }
    }
    log.info("Page of event {} sent on {} stream(s)", eventId, sent);
  }

  /**
   * Ends {@code userId}'s access to the event's live streams on every instance of Core, once the
   * current transaction commits.
   */
  public void endAccess(UUID userId, UUID eventId) {
    accessEnds.announce(userId, eventId);
  }

  /** Closes {@code userId}'s streams of the event that this instance holds. */
  public void closeStreamsOf(UUID userId, UUID eventId) {
    List<Stream> open = streams.get(eventId);
    if (open == null) {
      return;
    }
    int closed = 0;
    for (Stream stream : open) {
      if (stream.userId().equals(userId)) {
        unsubscribe(eventId, stream);
        stream.end().run();
        closed++;
      }
    }
    if (closed > 0) {
      log.info("Closed {} stream(s) of user {} on event {}", closed, userId, eventId);
    }
  }

  private void unsubscribe(UUID eventId, Stream stream) {
    streams.computeIfPresent(
        eventId,
        (id, open) -> {
          open.remove(stream);
          return open.isEmpty() ? null : open;
        });
  }
}
