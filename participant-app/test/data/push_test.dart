import 'dart:async';
import 'dart:convert';

import 'package:crowded/data/app_store.dart';
import 'package:crowded/data/auth_api.dart';
import 'package:crowded/data/notifications_api.dart';
import 'package:crowded/data/push_api.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

const _participant = AuthSession(
  accessToken: 'token',
  userId: 'u-1',
  role: 'PARTICIPANT',
  email: 'ines@exemplo.pt',
);

/// Core's sign-in without a network: everyone gets [_participant].
class _Auth implements AuthApi {
  final calls = <String>[];
  void Function()? ended;

  @override
  Future<void> register({
    required String email,
    required String password,
  }) async {}

  @override
  Future<AuthSession> signIn({
    required String email,
    required String password,
  }) async => _participant;

  @override
  Future<AuthSession?> restore() async => null;

  @override
  Future<void> signOut() async => calls.add('signOut');

  @override
  Future<void> deleteAccount({required String password}) async =>
      calls.add('deleteAccount');

  @override
  http.Client client() => http.Client();

  @override
  set onEnded(void Function()? callback) => ended = callback;
}

class _Notifications implements NotificationsApi {
  final read = <String>[];

  @override
  Future<NotificationPage> list() async =>
      const NotificationPage(notifications: [], unread: 0);

  @override
  Future<void> markRead(String notificationId) async =>
      read.add(notificationId);

  @override
  Stream<LiveEvent> live() => StreamController<LiveEvent>().stream;
}

/// The phone's push service, as the test sets it up.
class _Push implements PushMessaging {
  _Push({this.allowed = true, this.initial});

  final bool allowed;
  final Map<String, dynamic>? initial;
  final refreshed = StreamController<String>.broadcast();
  final opened = StreamController<Map<String, dynamic>>.broadcast();
  int unregistered = 0;
  final log = <String>[];

  @override
  PushPlatform get platform => PushPlatform.android;

  @override
  Future<bool> requestPermission() async => allowed;

  @override
  Future<String?> token() async => 'fid-1';

  @override
  Stream<String> get tokenRefresh => refreshed.stream;

  @override
  Future<void> deleteToken() async {
    unregistered++;
    log.add('unregister');
  }

  @override
  Future<Map<String, dynamic>?> initialTap() async => initial;

  @override
  Stream<Map<String, dynamic>> get taps => opened.stream;
}

class _Devices implements PushDevicesApi {
  _Devices(this.log);

  final List<String> log;
  final registered = <(String, PushPlatform)>[];
  final removed = <String>[];
  bool fail = false;

  @override
  Future<String> register(String token, PushPlatform platform) async {
    if (fail) throw const NotificationsException('NETWORK');
    registered.add((token, platform));
    return 'device-${registered.length}';
  }

  @override
  Future<void> remove(String deviceId) async {
    removed.add(deviceId);
    log.add('remove $deviceId');
  }
}

Map<String, dynamic> _pushData({String type = 'OFFICIAL_CHANGE'}) => {
  'id': 'n-1',
  'type': type,
  'eventId': 'e-1',
  'causeId': 'c-9',
  'createdAt': '2026-12-08T10:00:00Z',
};

void main() {
  group('HttpPushDevicesApi', () {
    HttpPushDevicesApi api(MockClientHandler handler) => HttpPushDevicesApi(
      baseUrl: 'https://crowded.test/api',
      client: () => MockClient(handler),
    );

    test('registers the installation and returns its device', () async {
      late http.Request sent;
      final id = await api((request) async {
        sent = request;
        return http.Response('{"deviceId":"d-1"}', 200);
      }).register('fid-1', PushPlatform.ios);

      expect(id, 'd-1');
      expect(sent.method, 'POST');
      expect(
        sent.url.toString(),
        'https://crowded.test/api/notifications/devices',
      );
      expect(jsonDecode(sent.body), {'token': 'fid-1', 'platform': 'IOS'});
    });

    test('reports an answer without a device as invalid', () async {
      for (final body in ['{}', 'not json']) {
        await expectLater(
          api((_) async => http.Response(body, 200))
              .register('fid-1', PushPlatform.android),
          throwsA(
            isA<NotificationsException>().having(
              (e) => e.code,
              'code',
              'INVALID_RESPONSE',
            ),
          ),
        );
      }
    });

    test('removes a device', () async {
      late http.Request sent;
      await api((request) async {
        sent = request;
        return http.Response('', 204);
      }).remove('d-1');

      expect(sent.method, 'DELETE');
      expect(
        sent.url.toString(),
        'https://crowded.test/api/notifications/devices/d-1',
      );
    });

    test('reports a refusal with its code', () async {
      await expectLater(
        api((_) async => http.Response('{"code":"DEVICE_NOT_FOUND"}', 404))
            .remove('d-1'),
        throwsA(
          isA<NotificationsException>().having(
            (e) => e.code,
            'code',
            'DEVICE_NOT_FOUND',
          ),
        ),
      );
    });
  });

  group('AppStore push', () {
    late _Auth auth;
    late _Notifications notifications;

    setUp(() {
      auth = _Auth();
      notifications = _Notifications();
    });

    AppStore store(_Push push, _Devices devices) => AppStore(
      auth: auth,
      notifications: notifications,
      push: push,
      pushDevicesApi: devices,
    );

    Future<void> signIn(AppStore s) async {
      expect(await s.signIn(email: 'ines@exemplo.pt', password: 'x'), isNull);
      await pumpEventQueue();
    }

    test(
      'registers the phone after sign-in when notifications are allowed',
      () async {
        final push = _Push();
        final devices = _Devices(push.log);

        await signIn(store(push, devices));

        expect(devices.registered, [('fid-1', PushPlatform.android)]);
      },
    );

    test('registers nothing when notifications are not allowed', () async {
      final push = _Push(allowed: false);
      final devices = _Devices(push.log);

      await signIn(store(push, devices));

      expect(devices.registered, isEmpty);
    });

    test('registers again when the push service registers anew', () async {
      final push = _Push();
      final devices = _Devices(push.log);
      await signIn(store(push, devices));

      push.refreshed.add('fid-2');
      await pumpEventQueue();

      expect(devices.registered.map((r) => r.$1), ['fid-1', 'fid-2']);
    });

    test('a failed registration leaves the app signed in', () async {
      final push = _Push();
      final devices = _Devices(push.log)..fail = true;
      final s = store(push, devices);

      await signIn(s);

      expect(s.signedIn, isTrue);
      expect(devices.registered, isEmpty);
    });

    test(
      'signing out removes the registration before the session ends',
      () async {
        final push = _Push();
        final devices = _Devices(push.log);
        final s = store(push, devices);
        await signIn(s);

        s.signOut();
        await pumpEventQueue();

        expect(devices.removed, ['device-1']);
        expect(push.log, ['remove device-1', 'unregister']);
        expect(auth.calls, ['signOut']);
        expect(s.signedIn, isFalse);
      },
    );

    test('an ended session unregisters from the push service', () async {
      final push = _Push();
      final devices = _Devices(push.log);
      final s = store(push, devices);
      await signIn(s);

      auth.ended!();
      await pumpEventQueue();

      expect(push.unregistered, 1);
      expect(devices.removed, isEmpty);
      expect(s.signedIn, isFalse);
    });

    test('an opened push leads to its item and is marked read', () async {
      final push = _Push();
      final s = store(push, _Devices(push.log));
      final opened = <String>[];
      s.pushOpened.listen(opened.add);
      await signIn(s);

      push.opened.add(_pushData());
      push.opened.add(_pushData(type: 'OPERATIONAL_ALERT'));
      push.opened.add({'type': 'UNKNOWN'});
      await pumpEventQueue();

      expect(opened, ['/event/e-1/change/c-9', '/event/e-1']);
      expect(notifications.read, ['n-1', 'n-1']);
    });

    test('the push that started the app is opened once signed in', () async {
      final push = _Push(initial: _pushData());
      final s = store(push, _Devices(push.log));
      final opened = <String>[];
      s.pushOpened.listen(opened.add);

      await signIn(s);
      s.signOut();
      await signIn(s);

      expect(opened, ['/event/e-1/change/c-9']);
    });

    test('without a push service nothing is registered', () async {
      final devices = _Devices([]);
      final s = AppStore(
        auth: auth,
        notifications: notifications,
        pushDevicesApi: devices,
      );

      await signIn(s);
      s.signOut();
      await pumpEventQueue();

      expect(devices.registered, isEmpty);
      expect(auth.calls, ['signOut']);
    });
  });
}
