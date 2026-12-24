package com.crowded.core.connection.application.service;

import static com.crowded.core.connection.ConnectionTestData.NOW;
import static com.crowded.core.connection.ConnectionTestData.ticketOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.crowded.core.connection.domain.model.EventConnection;
import com.crowded.core.connection.domain.repository.ConnectionRepository;
import com.crowded.core.event.application.service.LiveEventPages;
import com.crowded.core.shared.domain.exception.NotFoundException;
import com.crowded.core.ticket.domain.repository.TicketRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ConnectionRemovalServiceTest {

  private static final UUID USER = UUID.randomUUID();
  private static final UUID EVENT = UUID.randomUUID();

  private final ConnectionRepository connections = mock(ConnectionRepository.class);
  private final TicketRepository tickets = mock(TicketRepository.class);
  private final LiveEventPages live = mock(LiveEventPages.class);
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final ConnectionRemovalService service =
      new ConnectionRemovalService(connections, tickets, live, meters);

  private EventConnection stored(UUID owner) {
    EventConnection connection = EventConnection.restore(UUID.randomUUID(), owner, EVENT, NOW);
    when(connections.findById(connection.getId())).thenReturn(Optional.of(connection));
    return connection;
  }

  @Test
  void removesTheConnectionAndEndsTheLiveStreamsOnceNothingConnectsThemToTheEvent() {
    EventConnection connection = stored(USER);
    when(connections.isConnected(USER, EVENT)).thenReturn(false);

    service.remove(USER, connection.getId());

    var order = inOrder(connections, live);
    order.verify(connections).remove(connection);
    order.verify(live).endAccess(USER, EVENT);
    assertThat(
            meters.get("crowded.connections.removed").tag("type", "ACCESS_CODE").counter().count())
        .isEqualTo(1);
  }

  @Test
  void keepsTheStreamsWhenAnotherConnectionStillGivesAccess() {
    EventConnection connection = stored(USER);
    when(connections.isConnected(USER, EVENT)).thenReturn(true);

    service.remove(USER, connection.getId());

    verify(connections).remove(connection);
    verify(live, never()).endAccess(USER, EVENT);
  }

  @Test
  void countsARemovedTicketApartFromAJoinedPublicEvent() {
    EventConnection connection = stored(USER);
    when(tickets.findById(connection.getId())).thenReturn(Optional.of(ticketOf(connection)));

    service.remove(USER, connection.getId());

    assertThat(meters.get("crowded.connections.removed").tag("type", "TICKET").counter().count())
        .isEqualTo(1);
  }

  @Test
  void answersAConnectionOfAnotherParticipantAsMissingAndRemovesNothing() {
    EventConnection connection = stored(UUID.randomUUID());

    assertThatThrownBy(() -> service.remove(USER, connection.getId()))
        .isInstanceOfSatisfying(
            NotFoundException.class,
            e -> assertThat(e.getCode()).isEqualTo("CONNECTION_NOT_FOUND"));

    verify(connections, never()).remove(connection);
    verifyNoInteractions(live);
  }

  @Test
  void answersAConnectionThatDoesNotExistAsMissing() {
    UUID unknown = UUID.randomUUID();
    when(connections.findById(unknown)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.remove(USER, unknown))
        .isInstanceOfSatisfying(
            NotFoundException.class,
            e -> assertThat(e.getCode()).isEqualTo("CONNECTION_NOT_FOUND"));

    verifyNoInteractions(live);
  }

  @Test
  void endsTheStreamsOfEveryEventOfADeletedAccountOnce() {
    UUID other = UUID.randomUUID();
    when(connections.findByUser(USER))
        .thenReturn(
            List.of(
                EventConnection.restore(UUID.randomUUID(), USER, EVENT, NOW),
                EventConnection.restore(UUID.randomUUID(), USER, EVENT, NOW),
                EventConnection.restore(UUID.randomUUID(), USER, other, NOW)));

    service.endLiveAccessOf(USER);

    verify(live).endAccess(USER, EVENT);
    verify(live).endAccess(USER, other);
  }
}
