import 'dart:async';
import 'dart:typed_data';

import 'package:crowded/data/app_store.dart';
import 'package:crowded/data/auth_api.dart';
import 'package:crowded/data/connections_api.dart';
import 'package:crowded/data/events_api.dart';
import 'package:crowded/data/models.dart';
import 'package:crowded/data/notifications_api.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

const _event = '30000000-0000-4000-8000-000000000002';
final _now = DateTime(2026, 11, 18, 15);

/// Core's connections: one public event, and what it does with a removal.
class _Connections implements ConnectionsApi {
  final removed = <String>[];

  /// The error code Core answers a removal with, or null to accept it.
  String? refuseWith;
  var listed = 0;

  @override
  Future<JoinedEvent> joinWithAccessCode(String accessCode) async =>
      const JoinedEvent(connectionId: 'c-new', eventId: _event);

  @override
  Future<MyConnections> myConnections() async {
    listed++;
    return MyConnections(
      events: [
        ConnectedEvent(
          event: Event(
            id: _event,
            name: 'Arraial',
            venue: 'Fontainhas',
            city: '',
            start: DateTime(2026, 12, 3, 20),
            art: const EventArt(Color(0xFF3C50AA), Color(0xFF14142D)),
            joinedWithAccessCode: true,
          ),
          connectionId: 'c-1',
        ),
      ],
      syncedAt: _now,
    );
  }

  @override
  Future<void> remove(String connectionId) async {
    final code = refuseWith;
    if (code != null) throw ConnectionsApiException(code);
    removed.add(connectionId);
  }
}

/// Core's page of the event, which a test can start refusing.
class _Events implements EventsApi {
  String? failWith;

  @override
  Future<EventPage> page(String eventId) async {
    if (failWith != null) throw EventsException(failWith!);
    return eventPageFromJson({
      'id': eventId,
      'name': 'Arraial',
      'status': 'SCHEDULED',
      'startDateTime': '2026-12-03T20:00:00Z',
      'venue': {'name': 'Fontainhas', 'district': 'Porto'},
      'organization': {'id': 'o-1', 'name': 'Arraiais do Porto'},
    })!;
  }

  @override
  Future<List<CoreChange>> changes(String eventId) async => [];

  @override
  Stream<EventPage> live(String eventId) =>
      StreamController<EventPage>().stream;

  @override
  Future<Uint8List> image(String eventId) async =>
      throw const EventsException('EVENT_IMAGE_NOT_FOUND');
}

class _QuietNotifications implements NotificationsApi {
  @override
  Future<NotificationPage> list() async =>
      const NotificationPage(notifications: [], unread: 0);

  @override
  Future<void> markRead(String notificationId) async {}

  @override
  Stream<LiveEvent> live() => StreamController<LiveEvent>().stream;
}

void main() {
  late _Connections connections;
  late _Events events;
  late AppStore store;

  setUp(() async {
    connections = _Connections();
    events = _Events();
    store = AppStore(
      clock: () => _now,
      notifications: _QuietNotifications(),
      events: events,
      session: const AuthSession(
        accessToken: 'token',
        userId: 'u-1',
        role: 'PARTICIPANT',
        email: 'ana@crowded.test',
      ),
      connectionsApi: connections,
    );
    await store.refreshConnections();
    await store.refreshEvent(_event);
  });

  test('asks Core to delete the connection, then forgets the event', () async {
    expect(store.isConnected(_event), isTrue);
    store.notificationSettings.perEvent[_event] = {
      NotificationKind.alert: false,
    };

    final error = await store.leaveEvent(_event);

    expect(error, isNull);
    expect(connections.removed, ['c-1']);
    expect(store.isConnected(_event), isFalse);
    expect(store.eventById(_event), isNull);
    expect(store.connections, isEmpty);
    expect(store.leftAt(_event), _now);
    expect(store.syncOf(_event)?.failure, 'NOT_CONNECTED');
    expect(store.notificationSettings.perEvent, isNot(contains(_event)));
  });

  test('loads the list again so an older one cannot bring it back', () async {
    final before = connections.listed;

    await store.leaveEvent(_event);
    await Future<void>.delayed(Duration.zero);

    expect(connections.listed, greaterThan(before));
  });

  test('keeps the event and says so when Core cannot be reached', () async {
    connections.refuseWith = 'NETWORK';

    final error = await store.leaveEvent(_event);

    expect(error, startsWith('Não foi possível remover o evento'));
    expect(store.isConnected(_event), isTrue);
    expect(store.leftAt(_event), isNull);
    expect(store.connections, hasLength(1));
  });

  test('takes a connection Core no longer has as removed', () async {
    connections.refuseWith = 'CONNECTION_NOT_FOUND';

    final error = await store.leaveEvent(_event);

    expect(error, isNull);
    expect(store.isConnected(_event), isFalse);
  });

  test('deletes what it saved of an event that Core refuses', () async {
    events.failWith = 'NOT_CONNECTED';

    await store.refreshEvent(_event);

    expect(store.eventById(_event), isNull);
    expect(store.isConnected(_event), isFalse);
    expect(store.leftAt(_event), _now);
    expect(store.syncOf(_event)?.failure, 'NOT_CONNECTED');
  });

  test('removes the connection made with the access code just typed', () async {
    final id = await store.joinWithAccessCode('SAOJOAO26');

    await store.leaveEvent(id!);

    expect(connections.removed, ['c-new']);
  });
}
