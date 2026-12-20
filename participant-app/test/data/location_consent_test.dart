import 'package:crowded/data/app_store.dart';
import 'package:crowded/data/auth_api.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/offline_fakes.dart';

AuthSession _session({bool? consent}) => AuthSession(
  accessToken: 'token',
  userId: 'u-1',
  role: 'PARTICIPANT',
  email: 'ana@crowded.test',
  locationConsentGranted: consent,
);

void main() {
  Future<AppStore> restored(bool? consent) async {
    final store = AppStore(
      auth: FakeAuth(restored: _session(consent: consent)),
      notifications: QuietNotifications(),
    );
    await store.restoreSession();
    return store;
  }

  test('a participant who allowed the location is not asked again', () async {
    expect((await restored(true)).locationAllowed, isTrue);
  });

  test('a participant who refused or was never asked is asked', () async {
    expect((await restored(false)).locationAllowed, isFalse);
    expect((await restored(null)).locationAllowed, isFalse);
  });

  test('signing in reads the consent kept in Core', () async {
    final store = AppStore(
      auth: FakeAuth(restored: _session(consent: true)),
      notifications: QuietNotifications(),
    );

    await store.signIn(email: 'ana@crowded.test', password: 'crowded-demo');
    await Future<void>.delayed(Duration.zero);

    expect(store.locationAllowed, isTrue);
  });
}
