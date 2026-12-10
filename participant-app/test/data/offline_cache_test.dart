import 'package:crowded/data/offline_cache.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';

OfflineSnapshot _snapshot(String userId) => OfflineSnapshot(
  userId: userId,
  connections: {'syncedAt': '2026-11-18T14:00:00Z', 'connections': []},
  entryCodes: const {'c-1': 'QR-1'},
);

void main() {
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  test('keeps the snapshot for the same participant', () async {
    final cache = SecureOfflineCache(isWeb: false);

    await cache.write(_snapshot('u-1'));
    final read = await cache.read('u-1');

    expect(read?.connections['syncedAt'], '2026-11-18T14:00:00Z');
    expect(read?.entryCodes, {'c-1': 'QR-1'});
  });

  test('gives another participant nothing and deletes what was kept', () async {
    final cache = SecureOfflineCache(isWeb: false);
    await cache.write(_snapshot('u-1'));

    expect(await cache.read('u-2'), isNull);
    expect(await cache.read('u-1'), isNull);
  });

  test('keeps no entry code in a browser', () async {
    final cache = SecureOfflineCache(isWeb: true);

    await cache.write(_snapshot('u-1'));
    final read = await cache.read('u-1');

    expect(read?.connections['syncedAt'], '2026-11-18T14:00:00Z');
    expect(read?.entryCodes, isEmpty);
  });

  test('a deletion is not overtaken by an earlier write', () async {
    final cache = SecureOfflineCache(isWeb: false);

    final write = cache.write(_snapshot('u-1'));
    final clear = cache.clear();
    await Future.wait([write, clear]);

    expect(await cache.read('u-1'), isNull);
  });

  test('reads nothing from a damaged entry', () async {
    FlutterSecureStorage.setMockInitialValues({
      'crowded.offlineCache': '{not json',
    });

    expect(await SecureOfflineCache().read('u-1'), isNull);
  });
}
