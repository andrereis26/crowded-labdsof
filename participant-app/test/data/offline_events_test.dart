import 'dart:async';

import 'package:crowded/data/app_store.dart';
import 'package:crowded/data/auth_api.dart';
import 'package:crowded/data/notifications_api.dart';
import 'package:crowded/data/offline_cache.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/offline_fakes.dart';

final _now = DateTime(2026, 11, 18, 15);

AppStore _store(
  MemoryOfflineCache cache,
  ListApi api, {
  PagesApi? pages,
  FakeAuth? auth,
  bool signedIn = true,
}) => AppStore(
  clock: () => _now,
  auth: auth ?? FakeAuth(),
  notifications: QuietNotifications(),
  events: pages ?? PagesApi(),
  session: signedIn ? participant : null,
  connectionsApi: api,
  offlineCache: cache,
);

Future<void> _settle() => Future<void>.delayed(Duration.zero);

void main() {
  test('keeps Core\'s list on the device when it loads', () async {
    final cache = MemoryOfflineCache();
    final store = _store(cache, ListApi());

    await store.refreshConnections();

    expect(cache.kept?.userId, 'u-1');
    expect((cache.kept?.connections['connections'] as List).length, 2);
  });

  test('shows what the device kept before Core answers', () async {
    final cache = MemoryOfflineCache()
      ..kept = OfflineSnapshot(userId: 'u-1', connections: coreConnections());
    final api = ListApi()..hold = Completer<void>();
    final store = _store(cache, api, signedIn: false);

    await store.restoreSession();
    await _settle();

    expect(store.connections.map((c) => c.event.name), [
      'Concerto no Coliseu',
      'Arraial',
    ]);
    final ticket = store.connections.first.ticket;
    expect(
      (ticket?.gate, ticket?.sector, ticket?.seat),
      ('B', 'Plateia', '12'),
    );
    expect(store.connections.first.event.venue, 'Coliseu do Porto');
    expect(store.connections.first.event.changes, hasLength(1));
    expect(store.connectionsSyncedAt, DateTime.utc(2026, 11, 18, 14).toLocal());
  });

  test('shows what Core answers over what the device kept', () async {
    final cache = MemoryOfflineCache()
      ..kept = OfflineSnapshot(userId: 'u-1', connections: coreConnections());
    final api = ListApi(
      json: coreConnections(syncedAt: '2026-11-18T14:30:00Z'),
    );
    final store = _store(cache, api, signedIn: false);

    await store.restoreSession();
    await store.refreshConnections();
    await _settle();

    expect(
      store.connectionsSyncedAt,
      DateTime.utc(2026, 11, 18, 14, 30).toLocal(),
    );
  });

  test('shows nothing that another participant left on the device', () async {
    final cache = MemoryOfflineCache()
      ..kept = OfflineSnapshot(userId: 'u-2', connections: coreConnections());
    final store = _store(cache, ListApi(), signedIn: false);

    await store.restoreSession();
    await _settle();

    expect(store.connections, isEmpty);
  });

  test('deletes everything kept when Core ends the session', () async {
    final cache = MemoryOfflineCache();
    final auth = FakeAuth();
    final store = _store(cache, ListApi(), auth: auth);
    await store.refreshConnections();

    auth.ended!();
    await _settle();

    expect(cache.kept, isNull);
    expect(store.connections, isEmpty);
  });

  test(
    'deletes what the device kept when the app starts with an ended session',
    () async {
      final cache = MemoryOfflineCache()
        ..kept = OfflineSnapshot(userId: 'u-1', connections: coreConnections());
      final auth = FakeAuth(restored: null);
      final store = _store(cache, ListApi(), auth: auth, signedIn: false);

      await store.restoreSession();
      auth.ended!();
      await _settle();

      expect(cache.kept, isNull);
    },
  );

  test('deletes what the device kept when an organization signs in', () async {
    final cache = MemoryOfflineCache()
      ..kept = OfflineSnapshot(userId: 'u-1', connections: coreConnections());
    final auth = FakeAuth(
      restored: const AuthSession(
        accessToken: 'token',
        userId: 'o-1',
        role: 'ORGANIZATION',
        email: 'staff@crowded.test',
      ),
    );
    final store = _store(cache, ListApi(), auth: auth, signedIn: false);

    await store.restoreSession();
    await _settle();

    expect(cache.kept, isNull);
  });

  test('keeps the notice while the list is asked for again', () async {
    final api = ListApi();
    final store = _store(MemoryOfflineCache(), api);
    await store.refreshConnections();
    api.failWith = 'NETWORK';
    await store.refreshConnections();

    api.hold = Completer<void>();
    final retry = store.refreshConnections();

    expect(store.connectionsStatus, ConnectionsStatus.loading);
    expect(store.connectionsOffline, isTrue);
    api.hold!.complete();
    await retry;
  });

  test('keeps showing the list when Core cannot be reached', () async {
    final cache = MemoryOfflineCache();
    final api = ListApi();
    final store = _store(cache, api);
    await store.refreshConnections();
    expect(store.connectionsOffline, isFalse);

    api.failWith = 'NETWORK';
    await store.refreshConnections();

    expect(store.connections, hasLength(2));
    expect(store.connectionsOffline, isTrue);
    expect(store.connectionsSavedAt, DateTime.utc(2026, 11, 18, 14).toLocal());
  });

  test('a refusal from Core is not taken for a lack of network', () async {
    final api = ListApi();
    final store = _store(MemoryOfflineCache(), api);
    await store.refreshConnections();

    api.failWith = 'HTTP_500';
    await store.refreshConnections();

    expect(store.connectionsOffline, isFalse);
  });

  test('an event page that cannot load shows what the list saved', () async {
    final cache = MemoryOfflineCache();
    final pages = PagesApi()..failWith = 'NETWORK';
    final store = _store(cache, ListApi(), pages: pages);
    await store.refreshConnections();

    await store.refreshEvent(offlineEvent);

    expect(store.showsSavedData(offlineEvent), isTrue);
    expect(
      store.savedAtFor(offlineEvent),
      DateTime.utc(2026, 11, 18, 14).toLocal(),
    );
  });

  test('deletes everything kept when the participant signs out', () async {
    final cache = MemoryOfflineCache();
    final store = _store(cache, ListApi());
    await store.refreshConnections();

    store.signOut();
    await _settle();

    expect(cache.kept, isNull);
    expect(cache.cleared, 1);
    expect(store.connections, isEmpty);
    expect(store.connectionsSyncedAt, isNull);
  });

  test(
    'deletes everything kept when the participant deletes the account',
    () async {
      final cache = MemoryOfflineCache()
        ..kept = OfflineSnapshot(
          userId: 'u-1',
          connections: coreConnections(),
          entryCodes: const {'c-ticket': 'QR-1'},
        );
      final store = _store(cache, ListApi(), signedIn: false);
      await store.restoreSession();
      await _settle();

      await store.deleteAccount(password: 'Certa-1!'); // ggignore
      await _settle();

      expect(cache.kept, isNull);
      expect(store.connections, isEmpty);
    },
  );

  test(
    'deletes the event and its code when the connection is removed',
    () async {
      final cache = MemoryOfflineCache()
        ..kept = OfflineSnapshot(
          userId: 'u-1',
          connections: coreConnections(),
          entryCodes: const {'c-ticket': 'QR-1', 'c-public': 'QR-2'},
        );
      final store = _store(cache, ListApi(), signedIn: false);
      await store.restoreSession();
      await _settle();

      final error = await store.leaveEvent(offlineEvent);

      expect(error, isNull);
      final left = (cache.kept!.connections['connections'] as List).map(
        (c) => (c as Map)['connectionId'],
      );
      expect(left, ['c-public']);
      expect(cache.kept!.entryCodes.keys, ['c-public']);
    },
  );

  testWidgets('finds out the network dropped, and that it came back', (
    tester,
  ) async {
    final api = ListApi();
    final notifications = LiveNotifications();
    final store = AppStore(
      clock: () => _now,
      auth: FakeAuth(),
      notifications: notifications,
      events: PagesApi(),
      session: participant,
      connectionsApi: api,
    );
    await store.refreshConnections();
    expect(store.connectionsOffline, isFalse);

    api.failWith = 'NETWORK';
    notifications.streams.last.addError(
      const NotificationsException('NETWORK'),
    );
    await tester.pump();
    expect(store.connectionsOffline, isTrue);
    expect(store.connections, hasLength(2));

    // A retry that fails again does not ask for the list again.
    final calls = api.calls;
    await tester.pump(const Duration(seconds: 6));
    notifications.streams.last.addError(
      const NotificationsException('NETWORK'),
    );
    await tester.pump();
    expect(api.calls, calls);

    api.failWith = null;
    await tester.pump(const Duration(seconds: 30));
    notifications.streams.last.add(const LiveOpened());
    await tester.pump();
    expect(store.connectionsOffline, isFalse);

    store.dispose();
  });
}
