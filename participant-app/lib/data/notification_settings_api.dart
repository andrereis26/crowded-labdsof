import 'dart:convert';

import 'package:http/http.dart' as http;

import 'auth_api.dart';
import 'models.dart';
import 'notifications_api.dart';

/// The participant's notification settings in Notifications (API Outline,
/// Notification center): which types they receive for every event and for
/// one event. Failures are [NotificationsException]s.
abstract interface class NotificationSettingsApi {
  /// `GET /notifications/settings`.
  Future<NotificationSettings> read();

  /// `PUT /notifications/settings`: for every event, or with [connectionId]
  /// for that connection's event.
  Future<void> change(
    NotificationKind kind, {
    required bool enabled,
    String? connectionId,
  });
}

/// [NotificationSettingsApi] over HTTP, with the session's client
/// ([AuthApi.client]).
class HttpNotificationSettingsApi implements NotificationSettingsApi {
  HttpNotificationSettingsApi({
    http.Client Function()? client,
    String baseUrl = apiBaseUrl,
  }) : _client = client ?? http.Client.new,
       _url = Uri.base
           .resolve(baseUrl.endsWith('/') ? baseUrl : '$baseUrl/')
           .resolve('notifications/settings');

  final http.Client Function() _client;
  final Uri _url;

  @override
  Future<NotificationSettings> read() async {
    final client = _client();
    try {
      final response = await sendToNotifications(
        client,
        http.Request('GET', _url),
      );
      final body = jsonDecode(await response.stream.bytesToString());
      if (body is! Map<String, dynamic>) {
        throw const NotificationsException('INVALID_RESPONSE');
      }
      return notificationSettingsFromJson(body);
    } on FormatException {
      throw const NotificationsException('INVALID_RESPONSE');
    } finally {
      client.close();
    }
  }

  @override
  Future<void> change(
    NotificationKind kind, {
    required bool enabled,
    String? connectionId,
  }) async {
    final client = _client();
    try {
      final request = http.Request('PUT', _url)
        ..headers['Content-Type'] = 'application/json'
        ..body = jsonEncode({
          'type': notificationTypeNames[kind],
          'enabled': enabled,
          'connectionId': ?connectionId,
        });
      final response = await sendToNotifications(client, request);
      await response.stream.drain<void>();
    } finally {
      client.close();
    }
  }
}

/// The settings as `GET /notifications/settings` answers them. Types this
/// version does not know are skipped.
NotificationSettings notificationSettingsFromJson(Map<String, dynamic> json) {
  final overall = <NotificationKind, bool>{};
  final perEvent = <String, Map<NotificationKind, bool>>{};
  final defaults = json['defaults'];
  if (defaults is List) {
    for (final item in defaults.whereType<Map<String, dynamic>>()) {
      final kind = notificationKindFromJson(item['type']);
      final enabled = item['enabled'];
      if (kind != null && enabled is bool) overall[kind] = enabled;
    }
  }
  final overrides = json['overrides'];
  if (overrides is List) {
    for (final item in overrides.whereType<Map<String, dynamic>>()) {
      final kind = notificationKindFromJson(item['type']);
      final eventId = item['eventId'];
      final enabled = item['enabled'];
      if (kind != null && eventId is String && enabled is bool) {
        (perEvent[eventId] ??= {})[kind] = enabled;
      }
    }
  }
  return NotificationSettings(overall: overall, perEvent: perEvent);
}
