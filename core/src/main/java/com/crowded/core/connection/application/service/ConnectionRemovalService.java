package com.crowded.core.connection.application.service;

import com.crowded.core.connection.domain.model.EventConnection;
import com.crowded.core.connection.domain.repository.ConnectionRepository;
import com.crowded.core.event.application.service.LiveEventPages;
import com.crowded.core.shared.domain.exception.NotFoundException;
import com.crowded.core.ticket.domain.repository.TicketRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Removes a participant's connection to an event: a ticket with its entry code, or a public event
 * joined with its access code. Their access ends with it, live streams included, unless another
 * connection still gives it.
 */
@Service
public class ConnectionRemovalService {

  private static final Logger log = LoggerFactory.getLogger(ConnectionRemovalService.class);

  private final ConnectionRepository connections;
  private final TicketRepository tickets;
  private final LiveEventPages live;
  private final MeterRegistry meters;

  ConnectionRemovalService(
      ConnectionRepository connections,
      TicketRepository tickets,
      LiveEventPages live,
      MeterRegistry meters) {
    this.connections = connections;
    this.tickets = tickets;
    this.live = live;
    this.meters = meters;
  }

  /**
   * Deletes {@code userId}'s connection {@code connectionId}. When they are no longer connected to
   * its event, their open live streams of it end on every instance of Core.
   *
   * @throws NotFoundException with {@code CONNECTION_NOT_FOUND} when there is no such connection or
   *     it belongs to someone else
   */
  @Transactional
  public void remove(UUID userId, UUID connectionId) {
    EventConnection connection =
        connections
            .findById(connectionId)
            .orElseThrow(
                () ->
                    new NotFoundException("CONNECTION_NOT_FOUND", "There is no such connection."));
    connection.checkCanBeRemovedBy(userId);
    String type = tickets.findById(connectionId).isPresent() ? "TICKET" : "ACCESS_CODE";
    connections.remove(connection);
    boolean stillConnected = connections.isConnected(userId, connection.getEventId());
    if (!stillConnected) {
      live.endAccess(userId, connection.getEventId());
    }
    log.info(
        "User {} removed connection {} to event {}: type={} stillConnected={}",
        userId,
        connectionId,
        connection.getEventId(),
        type,
        stillConnected);
    Counter.builder("crowded.connections.removed")
        .description("Connections removed by the participant, with a ticket or an access code")
        .tag("type", type)
        .register(meters)
        .increment();
  }

  /**
   * Ends every live stream of {@code userId} on every instance of Core, once the caller's
   * transaction commits: their account is being deleted, and their connections go with it.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void endLiveAccessOf(UUID userId) {
    connections.findByUser(userId).stream()
        .map(EventConnection::getEventId)
        .distinct()
        .forEach(eventId -> live.endAccess(userId, eventId));
  }
}
