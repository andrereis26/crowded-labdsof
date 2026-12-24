import 'dart:async';
import 'dart:typed_data';

import 'package:crowded/data/auth_api.dart';
import 'package:crowded/data/connections_api.dart';
import 'package:crowded/data/events_api.dart';
import 'package:crowded/data/models.dart' show Survey;
import 'package:crowded/data/notifications_api.dart';
import 'package:crowded/data/offline_cache.dart';
import 'package:crowded/data/tickets_api.dart';
import 'package:http/http.dart' as http;

const offlineEvent = '30000000-0000-4000-8000-000000000002';
const otherEvent = '30000000-0000-4000-8000-000000000003';

const participant = AuthSession(
  accessToken: 'token',
  userId: 'u-1',
  role: 'PARTICIPANT',
  email: 'ana@crowded.test',
);

/// `GET /me/connections` as Core sends it: a ticket with a time change and
/// an alert, and a public event.
Map<String, dynamic> coreConnections({
  String syncedAt = '2026-11-18T14:00:00Z',
}) => {
  'syncedAt': syncedAt,
  'connections': [
    {
      'connectionId': 'c-ticket',
      'type': 'TICKET',
      'event': {
        'id': offlineEvent,
        'name': 'Concerto no Coliseu',
        'status': 'SCHEDULED',
        'startDateTime': '2026-12-03T20:00:00Z',
        'doorsOpenAt': '2026-12-03T19:00:00Z',
        'venueName': 'Coliseu do Porto',
        'latestChange': {
          'id': 'ch-1',
          'type': 'TIME_CHANGE',
          'previousValue': {'startDateTime': '2026-12-03T19:30:00Z'},
          'newValue': {'startDateTime': '2026-12-03T20:00:00Z'},
          'provenance': {
            'sourceType': 'ORGANIZATION',
            'sourceName': 'Coliseu',
            'lastUpdatedAt': '2026-11-18T10:00:00Z',
          },
        },
        'activeAlerts': [],
      },
      'ticket': {
        'gate': 'B',
        'sector': 'Plateia',
        'seat': '12',
        'hasEntryCode': true,
        'importMethod': 'PDF_UPLOAD',
        'importedAt': '2026-11-10T09:30:00Z',
      },
    },
    {
      'connectionId': 'c-public',
      'type': 'ACCESS_CODE',
      'event': {
        'id': otherEvent,
        'name': 'Arraial',
        'status': 'SCHEDULED',
        'startDateTime': '2026-12-05T20:00:00Z',
        'venueName': 'Fontainhas',
        'activeAlerts': [],
      },
    },
  ],
};

/// A device's storage that lives in memory.
class MemoryOfflineCache implements OfflineCache {
  OfflineSnapshot? kept;
  var cleared = 0;

  @override
  Future<OfflineSnapshot?> read(String userId) async =>
      kept?.userId == userId ? kept : null;

  @override
  Future<void> write(OfflineSnapshot snapshot) async => kept = snapshot;

  @override
  Future<void> clear() async {
    cleared++;
    kept = null;
  }
}

/// Core's list, which a test can make unreachable or hold back.
class ListApi implements ConnectionsApi {
  ListApi({Map<String, dynamic>? json}) : json = json ?? coreConnections();

  Map<String, dynamic> json;
  String? failWith;

  /// While set, the answer waits for it.
  Completer<void>? hold;

  /// How many times the list was asked for.
  int calls = 0;

  @override
  Future<MyConnections> myConnections() async {
    calls++;
    await hold?.future;
    final code = failWith;
    if (code != null) throw ConnectionsApiException(code);
    return myConnectionsFromJson(json)!;
  }

  @override
  Future<JoinedEvent> joinWithAccessCode(String accessCode) async =>
      const JoinedEvent(connectionId: 'c-public', eventId: otherEvent);

  @override
  Future<void> remove(String connectionId) async {
    json = {
      ...json,
      'connections': [
        for (final c in json['connections'] as List)
          if ((c as Map)['connectionId'] != connectionId) c,
      ],
    };
  }
}

/// Core's event pages, which a test can make unreachable.
class PagesApi implements EventsApi {
  @override
  Future<List<Survey>> surveys(String eventId) async => const [];

  @override
  Future<String> answerSurvey(String surveyId, String answer) async => answer;

  String? failWith;

  @override
  Future<EventPage> page(String eventId) async {
    if (failWith != null) throw EventsException(failWith!);
    return eventPageFromJson({
      'id': eventId,
      'name': 'Concerto no Coliseu',
      'status': 'SCHEDULED',
      'startDateTime': '2026-12-03T20:00:00Z',
      'venue': {'name': 'Coliseu do Porto', 'district': 'Porto'},
      'organization': {'id': 'o-1', 'name': 'Coliseu'},
    })!;
  }

  @override
  Future<List<CoreChange>> changes(String eventId) async {
    if (failWith != null) throw EventsException(failWith!);
    return [];
  }

  @override
  Stream<EventPage> live(String eventId) =>
      StreamController<EventPage>().stream;

  @override
  Future<Uint8List> image(String eventId) async =>
      throw const EventsException('EVENT_IMAGE_NOT_FOUND');
}

class QuietNotifications implements NotificationsApi {
  @override
  Future<NotificationPage> list() async =>
      const NotificationPage(notifications: [], unread: 0);

  @override
  Future<void> markRead(String notificationId) async {}

  @override
  Stream<LiveEvent> live() => StreamController<LiveEvent>().stream;
}

/// Core's sign-in, with the session of an earlier visit.
class FakeAuth implements AuthApi {
  FakeAuth({this.restored = participant});

  final AuthSession? restored;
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
  }) async => participant;

  @override
  Future<AuthSession?> restore() async => restored;

  @override
  Future<void> signOut() async {}

  /// Core's refusal to delete the account; null to delete it.
  String? deletionRefusal;

  /// The passwords the deletion was confirmed with.
  final deletions = <String>[];

  @override
  Future<void> deleteAccount({required String password}) async {
    deletions.add(password);
    if (deletionRefusal != null) throw AuthException(deletionRefusal!);
  }

  @override
  http.Client client() => http.Client();

  @override
  set onEnded(void Function()? callback) => ended = callback;
}

/// Notifications whose live stream the test opens and closes.
class LiveNotifications extends QuietNotifications {
  final streams = <StreamController<LiveEvent>>[];

  @override
  Stream<LiveEvent> live() {
    final stream = StreamController<LiveEvent>();
    streams.add(stream);
    return stream.stream;
  }
}

/// Core's entry codes, which a test can make unreachable or refuse.
class CodesApi implements TicketsApi {
  CodesApi({this.codes = const {'c-ticket': 'QR-ABC-4821'}});

  Map<String, String> codes;
  String? failWith;

  /// The tickets asked for.
  final asked = <String>[];

  @override
  Future<String> entryCode(String ticketId) async {
    asked.add(ticketId);
    final code = failWith;
    if (code != null) throw TicketsApiException(code);
    final value = codes[ticketId];
    if (value == null) throw const TicketsApiException('TICKET_NOT_FOUND');
    return value;
  }

  @override
  Future<TicketUploadResult> upload(Uint8List bytes, String fileName) =>
      throw UnimplementedError();

  @override
  Future<TicketConnected> submitEventCode(String importId, String eventCode) =>
      throw UnimplementedError();
}
