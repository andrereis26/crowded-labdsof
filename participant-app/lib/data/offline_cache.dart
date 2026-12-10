import 'dart:async';
import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

/// What the device keeps of one participant's events, to show them without
/// network.
class OfflineSnapshot {
  const OfflineSnapshot({
    required this.userId,
    required this.connections,
    this.entryCodes = const {},
  });

  final String userId;

  /// Core's answer to `GET /me/connections`, as it sent it.
  final Map<String, dynamic> connections;

  /// The entry code of each ticket, by connection id. Only a phone keeps
  /// them: a browser's storage can be read by the page's scripts.
  final Map<String, String> entryCodes;

  Map<String, dynamic> toJson({required bool withEntryCodes}) => {
    'userId': userId,
    'connections': connections,
    if (withEntryCodes) 'entryCodes': entryCodes,
  };

  static OfflineSnapshot? fromJson(Object? json) {
    if (json is! Map<String, dynamic>) return null;
    final userId = json['userId'];
    final connections = json['connections'];
    final codes = json['entryCodes'];
    if (userId is! String || connections is! Map<String, dynamic>) return null;
    return OfflineSnapshot(
      userId: userId,
      connections: connections,
      entryCodes: codes is Map<String, dynamic>
          ? {
              for (final entry in codes.entries)
                if (entry.value is String) entry.key: entry.value as String,
            }
          : const {},
    );
  }
}

/// The device's copy of the signed-in participant's events. Keeping it is
/// best effort: a failure never breaks the app.
abstract interface class OfflineCache {
  /// What is kept for [userId]; null when nothing is, or it is another
  /// participant's (which is then deleted).
  Future<OfflineSnapshot?> read(String userId);

  Future<void> write(OfflineSnapshot snapshot);

  /// Deletes everything kept: when the participant signs out or deletes the
  /// account.
  Future<void> clear();
}

/// [OfflineCache] in the platform's secure storage: the Keychain on iOS, the
/// Keystore on Android and encrypted storage in the browser.
class SecureOfflineCache implements OfflineCache {
  SecureOfflineCache({FlutterSecureStorage? storage, bool? isWeb})
    : _storage = storage ?? const FlutterSecureStorage(),
      _isWeb = isWeb ?? kIsWeb;

  static const _key = 'crowded.offlineCache';

  final FlutterSecureStorage _storage;
  final bool _isWeb;

  /// Reads, writes and deletes run one after another, so a deletion is never
  /// overtaken by an earlier write.
  Future<void> _queue = Future.value();

  Future<T> _run<T>(Future<T> Function() action) {
    final result = _queue.then((_) => action());
    _queue = result.then<void>((_) {}, onError: (Object _) {});
    return result;
  }

  @override
  Future<OfflineSnapshot?> read(String userId) => _run(() async {
    try {
      final stored = await _storage.read(key: _key);
      if (stored == null) return null;
      final snapshot = OfflineSnapshot.fromJson(jsonDecode(stored));
      if (snapshot != null && snapshot.userId == userId) return snapshot;
      await _storage.delete(key: _key);
    } on Object {
      // Unreadable: the next load from Core writes it again.
    }
    return null;
  });

  @override
  Future<void> write(OfflineSnapshot snapshot) => _run(() async {
    try {
      await _storage.write(
        key: _key,
        value: jsonEncode(snapshot.toJson(withEntryCodes: !_isWeb)),
      );
    } on Object {
      // Nothing is kept this time.
    }
  });

  @override
  Future<void> clear() => _run(() async {
    try {
      await _storage.delete(key: _key);
    } on Object {
      // Nothing was kept.
    }
  });
}
