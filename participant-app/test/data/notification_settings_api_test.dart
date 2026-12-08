import 'dart:convert';

import 'package:crowded/data/models.dart';
import 'package:crowded/data/notification_settings_api.dart';
import 'package:crowded/data/notifications_api.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

HttpNotificationSettingsApi _api(MockClientHandler handler) =>
    HttpNotificationSettingsApi(
      baseUrl: 'https://crowded.test/api',
      client: () => MockClient(handler),
    );

void main() {
  test('reads the overall settings and the choices per event', () async {
    late http.Request sent;
    final settings = await _api((request) async {
      sent = request;
      return http.Response(
        jsonEncode({
          'defaults': [
            {'type': 'OFFICIAL_CHANGE', 'enabled': true},
            {'type': 'WEATHER_WARNING', 'enabled': false},
            {'type': 'NEW_TYPE', 'enabled': false},
            {'type': 'RECOGNITION', 'enabled': 'no'},
          ],
          'overrides': [
            {
              'connectionId': 'c-1',
              'eventId': 'e-1',
              'type': 'OPERATIONAL_ALERT',
              'enabled': false,
            },
            {'connectionId': 'c-2', 'type': 'RECOGNITION', 'enabled': false},
          ],
        }),
        200,
      );
    }).read();

    expect(sent.method, 'GET');
    expect(
      sent.url.toString(),
      'https://crowded.test/api/notifications/settings',
    );
    expect(settings.isOn(NotificationKind.weather), isFalse);
    expect(settings.isOn(NotificationKind.recognition), isTrue);
    expect(settings.isOnFor('e-1', NotificationKind.alert), isFalse);
    expect(settings.isOnFor('e-1', NotificationKind.weather), isFalse);
    expect(settings.isOnFor('e-1', NotificationKind.officialChange), isTrue);
    expect(settings.perEvent.keys, ['e-1']);
  });

  test('turns a type off for every event', () async {
    late http.Request sent;
    await _api((request) async {
      sent = request;
      return http.Response('{}', 200);
    }).change(NotificationKind.request, enabled: false);

    expect(sent.method, 'PUT');
    expect(sent.headers['Content-Type'], startsWith('application/json'));
    expect(jsonDecode(sent.body), {
      'type': 'ORGANIZATION_SURVEY',
      'enabled': false,
    });
  });

  test('turns a type on for the event of one connection', () async {
    late http.Request sent;
    await _api(
      (request) async {
        sent = request;
        return http.Response('{}', 200);
      },
    ).change(NotificationKind.reportStatus, enabled: true, connectionId: 'c-1');

    expect(jsonDecode(sent.body), {
      'type': 'INCIDENT_STATUS',
      'enabled': true,
      'connectionId': 'c-1',
    });
  });

  test('reports a refusal with its code', () async {
    final api = _api(
      (_) async => http.Response('{"code":"CONNECTION_NOT_FOUND"}', 404),
    );

    await expectLater(
      api.change(NotificationKind.alert, enabled: false, connectionId: 'x'),
      throwsA(
        isA<NotificationsException>().having(
          (e) => e.code,
          'code',
          'CONNECTION_NOT_FOUND',
        ),
      ),
    );
  });

  test('reports a body it cannot read', () async {
    await expectLater(
      _api((_) async => http.Response('[', 200)).read(),
      throwsA(isA<NotificationsException>()),
    );
    await expectLater(
      _api((_) async => http.Response('[]', 200)).read(),
      throwsA(isA<NotificationsException>()),
    );
  });
}
