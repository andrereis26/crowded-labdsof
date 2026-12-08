import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:flutter/foundation.dart';

import 'push_api.dart';

/// [PushMessaging] through Firebase Cloud Messaging (ADR 0010). The Firebase
/// project's identifiers are given at build time with `--dart-define`; they
/// are not secret. Without them, or in a browser, the app has no push and
/// shows notifications in the notification center only.
class FirebasePushMessaging implements PushMessaging {
  FirebasePushMessaging._(this.platform, this._messaging);

  @override
  final PushPlatform platform;
  final FirebaseMessaging _messaging;

  static const _projectId = String.fromEnvironment('FIREBASE_PROJECT_ID');
  static const _apiKey = String.fromEnvironment('FIREBASE_API_KEY');
  static const _senderId = String.fromEnvironment(
    'FIREBASE_MESSAGING_SENDER_ID',
  );
  static const _androidAppId = String.fromEnvironment(
    'FIREBASE_ANDROID_APP_ID',
  );
  static const _iosAppId = String.fromEnvironment('FIREBASE_IOS_APP_ID');

  /// Starts Firebase on Android and iOS when the build names a project;
  /// otherwise null.
  static Future<PushMessaging?> start() async {
    if (kIsWeb) return null;
    final (platform, appId) = switch (defaultTargetPlatform) {
      TargetPlatform.android => (PushPlatform.android, _androidAppId),
      TargetPlatform.iOS => (PushPlatform.ios, _iosAppId),
      _ => (null, ''),
    };
    if (platform == null ||
        _projectId.isEmpty ||
        _apiKey.isEmpty ||
        _senderId.isEmpty ||
        appId.isEmpty) {
      return null;
    }
    try {
      await Firebase.initializeApp(
        options: FirebaseOptions(
          apiKey: _apiKey,
          appId: appId,
          messagingSenderId: _senderId,
          projectId: _projectId,
        ),
      );
      return FirebasePushMessaging._(platform, FirebaseMessaging.instance);
    } on Exception catch (e) {
      debugPrint('Push is off: Firebase did not start ($e)');
      return null;
    }
  }

  @override
  Future<bool> requestPermission() async {
    final settings = await _messaging.requestPermission();
    return settings.authorizationStatus == AuthorizationStatus.authorized ||
        settings.authorizationStatus == AuthorizationStatus.provisional;
  }

  /// Registers with FCM and waits for this installation's Firebase
  /// Installation ID, the push target Notifications sends to.
  @override
  Future<String?> token() async {
    final registered = _messaging.onRegistered.first;
    await _messaging.register();
    return registered.timeout(const Duration(seconds: 30));
  }

  @override
  Stream<String> get tokenRefresh => _messaging.onRegistered;

  @override
  Future<void> deleteToken() => _messaging.unregister();

  @override
  Future<Map<String, dynamic>?> initialTap() async =>
      (await _messaging.getInitialMessage())?.data;

  @override
  Stream<Map<String, dynamic>> get taps =>
      FirebaseMessaging.onMessageOpenedApp.map((message) => message.data);
}
