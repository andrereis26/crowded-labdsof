import 'dart:async';
import 'dart:convert';

import 'package:http/http.dart' as http;

import 'auth_api.dart';
import 'notifications_api.dart';

/// The phone's system, as Notifications names it. Browsers get no push.
enum PushPlatform { android, ios }

/// The app's registration for push in Notifications (API Outline,
/// Notification center). Failures are [NotificationsException]s.
abstract interface class PushDevicesApi {
  /// `POST /notifications/devices`: returns the device's id.
  Future<String> register(String token, PushPlatform platform);

  /// `DELETE /notifications/devices/{deviceId}`.
  Future<void> remove(String deviceId);
}

/// [PushDevicesApi] over HTTP, with the session's client ([AuthApi.client]).
class HttpPushDevicesApi implements PushDevicesApi {
  HttpPushDevicesApi({
    http.Client Function()? client,
    String baseUrl = apiBaseUrl,
  }) : _client = client ?? http.Client.new,
       _url = Uri.base
           .resolve(baseUrl.endsWith('/') ? baseUrl : '$baseUrl/')
           .resolve('notifications/devices');

  final http.Client Function() _client;
  final Uri _url;

  @override
  Future<String> register(String token, PushPlatform platform) async {
    final client = _client();
    try {
      final request = http.Request('POST', _url)
        ..headers['Content-Type'] = 'application/json'
        ..body = jsonEncode({
          'token': token,
          'platform': platform.name.toUpperCase(),
        });
      final response = await sendToNotifications(client, request);
      final body = jsonDecode(await response.stream.bytesToString());
      final deviceId = body is Map<String, dynamic> ? body['deviceId'] : null;
      if (deviceId is! String) {
        throw const NotificationsException('INVALID_RESPONSE');
      }
      return deviceId;
    } on FormatException {
      throw const NotificationsException('INVALID_RESPONSE');
    } finally {
      client.close();
    }
  }

  @override
  Future<void> remove(String deviceId) async {
    final client = _client();
    try {
      final response = await sendToNotifications(
        client,
        http.Request('DELETE', Uri.parse('$_url/$deviceId')),
      );
      await response.stream.drain<void>();
    } finally {
      client.close();
    }
  }
}

/// The phone's push service, so the store and its tests do not depend on
/// Firebase. The web build has none.
abstract interface class PushMessaging {
  PushPlatform get platform;

  /// Asks the participant to allow notifications; true when allowed.
  Future<bool> requestPermission();

  /// This installation's push target (its Firebase Installation ID), or
  /// null while the system has none.
  Future<String?> token();

  /// The push target again whenever the push service registers anew.
  Stream<String> get tokenRefresh;

  /// Unregisters from the push service, so pushes to this installation fail
  /// and Notifications removes it.
  Future<void> deleteToken();

  /// The data of the push that started the app from closed, once.
  Future<Map<String, dynamic>?> initialTap();

  /// The data of each push opened while the app was in the background.
  Stream<Map<String, dynamic>> get taps;
}
