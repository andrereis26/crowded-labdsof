import 'dart:async';

import 'package:crowded/data/app_store.dart';
import 'package:crowded/data/models.dart';
import 'package:crowded/data/offline_cache.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/offline_fakes.dart';

final _now = DateTime(2026, 11, 18, 15);

AppStore _store(
  MemoryOfflineCache cache,
  ListApi list,
  CodesApi codes, {
  bool signedIn = true,
}) => AppStore(
  clock: () => _now,
  auth: FakeAuth(),
  notifications: QuietNotifications(),
  events: PagesApi(),
  session: signedIn ? participant : null,
  connectionsApi: list,
  ticketsApi: codes,
  offlineCache: cache,
);

Future<void> _settle() => Future<void>.delayed(Duration.zero);

void main() {
  test('reads the code of the ticket from Core and keeps it', () async {
    final cache = MemoryOfflineCache();
    final codes = CodesApi();
    final store = _store(cache, ListApi(), codes);
    await store.refreshConnections();

    final result = await store.loadEntryCode(offlineEvent);

    expect(result.value, 'QR-ABC-4821');
    expect(codes.asked, ['c-ticket']);
    expect(store.savedEntryCode(offlineEvent), 'QR-ABC-4821');
    expect(cache.kept?.entryCodes, {'c-ticket': 'QR-ABC-4821'});
  });

  test('knows from Core\'s list that the ticket has a code', () async {
    final store = _store(MemoryOfflineCache(), ListApi(), CodesApi());
    await store.refreshConnections();

    expect(store.ticketFor(offlineEvent)?.hasEntryCode, isTrue);
  });

  test('shows the code the device kept when Core cannot be reached', () async {
    final cache = MemoryOfflineCache();
    final codes = CodesApi();
    final store = _store(cache, ListApi(), codes);
    await store.refreshConnections();
    await store.loadEntryCode(offlineEvent);
    codes.failWith = 'NETWORK';

    final result = await store.loadEntryCode(offlineEvent);

    expect(result.value, 'QR-ABC-4821');
  });

  test('shows the kept code at once after a restart', () async {
    final cache = MemoryOfflineCache()
      ..kept = OfflineSnapshot(
        userId: 'u-1',
        connections: coreConnections(),
        entryCodes: {'c-ticket': 'QR-ABC-4821'},
      );
    final list = ListApi()..hold = Completer<void>();
    final store = _store(cache, list, CodesApi(), signedIn: false);

    await store.restoreSession();
    await _settle();

    expect(store.savedEntryCode(offlineEvent), 'QR-ABC-4821');
  });

  test('says it is offline when there is no code kept', () async {
    final codes = CodesApi()..failWith = 'NETWORK';
    final store = _store(MemoryOfflineCache(), ListApi(), codes);
    await store.refreshConnections();

    final result = await store.loadEntryCode(offlineEvent);

    expect(result.value, isNull);
    expect(result.problem, EntryCodeProblem.offline);
  });

  test('says it failed when Core answers with an error', () async {
    final codes = CodesApi()..failWith = 'HTTP_500';
    final store = _store(MemoryOfflineCache(), ListApi(), codes);
    await store.refreshConnections();

    final result = await store.loadEntryCode(offlineEvent);

    expect(result.problem, EntryCodeProblem.failed);
  });

  test(
    'shows no code, not even the kept one, once the session ended',
    () async {
      final codes = CodesApi();
      final store = _store(MemoryOfflineCache(), ListApi(), codes);
      await store.refreshConnections();
      await store.loadEntryCode(offlineEvent);
      codes.failWith = 'UNAUTHORIZED';

      final result = await store.loadEntryCode(offlineEvent);

      expect(result.value, isNull);
      expect(result.problem, EntryCodeProblem.sessionEnded);
    },
  );

  test('drops the code and asks for the list when Core refuses it', () async {
    final cache = MemoryOfflineCache();
    final list = ListApi();
    final codes = CodesApi();
    final store = _store(cache, list, codes);
    await store.refreshConnections();
    await store.loadEntryCode(offlineEvent);
    codes.codes = {};
    final calls = list.calls;

    final result = await store.loadEntryCode(offlineEvent);

    expect(result.problem, EntryCodeProblem.gone);
    expect(store.savedEntryCode(offlineEvent), isNull);
    expect(list.calls, greaterThan(calls));
  });

  test('deletes the code with the ticket', () async {
    final cache = MemoryOfflineCache();
    final store = _store(cache, ListApi(), CodesApi());
    await store.refreshConnections();
    await store.loadEntryCode(offlineEvent);

    await store.leaveEvent(offlineEvent);
    await _settle();

    expect(store.savedEntryCode(offlineEvent), isNull);
    expect(cache.kept?.entryCodes, isEmpty);
  });

  test('deletes the code when the participant signs out', () async {
    final cache = MemoryOfflineCache();
    final store = _store(cache, ListApi(), CodesApi());
    await store.refreshConnections();
    await store.loadEntryCode(offlineEvent);

    store.signOut();
    await _settle();

    expect(cache.kept, isNull);
    expect(store.savedEntryCode(offlineEvent), isNull);
  });

  test('never prints the code in the text of its result', () {
    expect(
      const EntryCodeResult.code('QR-ABC-4821').toString(),
      isNot(contains('QR-ABC-4821')),
    );
  });
}
