import 'dart:async';
import 'dart:typed_data';

import 'package:crowded/app.dart';
import 'package:crowded/data/app_store.dart';
import 'package:crowded/data/auth_api.dart';
import 'package:crowded/data/connections_api.dart';
import 'package:crowded/data/events_api.dart';
import 'package:crowded/data/models.dart';
import 'package:crowded/data/notifications_api.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

const _event = '30000000-0000-4000-8000-000000000002';
final _now = DateTime(2026, 12, 3, 15);

/// The WCAG 2.1 AA checks Flutter can run: every tap target has a label, and
/// text has enough contrast.
Future<void> _expectAccessible(WidgetTester tester) async {
  await expectLater(tester, meetsGuideline(labeledTapTargetGuideline));
  await expectLater(tester, meetsGuideline(textContrastGuideline));
}

/// Core's connections: one public event.
class _Connections implements ConnectionsApi {
  @override
  Future<JoinedEvent> joinWithAccessCode(String accessCode) async =>
      const JoinedEvent(connectionId: 'c-1', eventId: _event);

  @override
  Future<MyConnections> myConnections() async => MyConnections(
    events: [
      ConnectedEvent(
        event: Event(
          id: _event,
          name: 'Arraial',
          venue: 'Fontainhas',
          city: '',
          start: _now.add(const Duration(hours: 5)),
          art: const EventArt(Color(0xFF3C50AA), Color(0xFF14142D)),
          joinedWithAccessCode: true,
        ),
        connectionId: 'c-1',
      ),
    ],
    syncedAt: _now,
  );

  @override
  Future<void> remove(String connectionId) async {}
}

Map<String, dynamic> _provenance(DateTime at, {required String type}) => {
  'sourceType': type,
  'sourceName': type == 'ORGANIZATION' ? 'Arraiais do Porto' : 'Participantes',
  'lastUpdatedAt': at.toUtc().toIso8601String(),
  'confirmed': type == 'ORGANIZATION',
  'stale': false,
  'staleAt': at.add(const Duration(minutes: 30)).toUtc().toIso8601String(),
};

Map<String, dynamic> _estimate({
  required String category,
  required String level,
  required DateTime confirmedAt,
  String? queuePoint,
  int? wait,
  String? crowd,
}) => {
  'categoryCode': category,
  'reportedQueuePoint': queuePoint,
  'reportedWaitMinutes': wait,
  'reportedCrowdLevel': crowd,
  'reportedAt': confirmedAt
      .subtract(const Duration(minutes: 5))
      .toUtc()
      .toIso8601String(),
  'confidenceLevel': level,
  'confirmations': {
    'yes': 5,
    'no': 1,
    'lastConfirmedAt': confirmedAt.toUtc().toIso8601String(),
  },
  'provenance': _provenance(confirmedAt, type: 'PARTICIPANT_ESTIMATE'),
};

/// Two estimates a participant reads: a queue and a problem at the venue.
/// The crowd one is hidden, because the organization published a crowd
/// level that is still current, unless [published] is false.
class _Events implements EventsApi {
  _Events({this.published = true, this.estimated = true});

  /// Whether the organization published anything about the venue.
  final bool published;

  /// Whether participants' reports made any estimate.
  final bool estimated;

  @override
  Future<List<Survey>> surveys(String eventId) async => const [];

  @override
  Future<String> answerSurvey(String surveyId, String answer) async => answer;

  @override
  Future<EventPage> page(String eventId) async => eventPageFromJson({
    'id': eventId,
    'name': 'Arraial',
    'status': 'SCHEDULED',
    'startDateTime': _now
        .add(const Duration(hours: 5))
        .toUtc()
        .toIso8601String(),
    'venue': {'name': 'Fontainhas', 'district': 'Porto'},
    'organization': {'id': 'o-1', 'name': 'Arraiais do Porto'},
    if (published)
      'crowd': {
        'level': 'MODERATE',
        'provenance': {
          ..._provenance(_now, type: 'ORGANIZATION'),
          'staleAt': _now
              .add(const Duration(minutes: 20))
              .toUtc()
              .toIso8601String(),
        },
      },
    'estimates': [
      if (estimated) ...[
        _estimate(
          category: 'QUEUE_LENGTH',
          level: 'MEDIUM',
          confirmedAt: _now.subtract(const Duration(minutes: 4)),
          queuePoint: 'Porta C',
          wait: 15,
        ),
        _estimate(
          category: 'ON_SITE_PROBLEM',
          level: 'HIGH',
          confirmedAt: _now.subtract(const Duration(minutes: 9)),
        ),
        _estimate(
          category: 'CROWD_LEVEL',
          level: 'HIGH',
          confirmedAt: _now.subtract(const Duration(minutes: 2)),
          crowd: 'FULL',
        ),
      ],
    ],
  })!;

  @override
  Future<List<CoreChange>> changes(String eventId) async => [];

  @override
  Stream<EventPage> live(String eventId) =>
      StreamController<EventPage>().stream;

  @override
  Future<Uint8List> image(String eventId) async =>
      throw const EventsException('EVENT_IMAGE_NOT_FOUND');
}

class _QuietNotifications implements NotificationsApi {
  @override
  Future<NotificationPage> list() async =>
      const NotificationPage(notifications: [], unread: 0);

  @override
  Future<void> markRead(String notificationId) async {}

  @override
  Stream<LiveEvent> live() => StreamController<LiveEvent>().stream;
}

Future<AppStore> _open(
  WidgetTester tester,
  Size size,
  String location, {
  _Events? events,
}) async {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final store = AppStore(
    clock: () => _now,
    notifications: _QuietNotifications(),
    events: events ?? _Events(),
    session: const AuthSession(
      accessToken: 'token',
      userId: 'u-1',
      role: 'PARTICIPANT',
      email: 'ana@crowded.test',
    ),
    connectionsApi: _Connections(),
  );
  await store.refreshConnections();
  await store.refreshEvent(_event);
  await tester.pumpWidget(CrowdedApp(store: store, initialLocation: location));
  await tester.pumpAndSettle();
  return store;
}

void main() {
  testWidgets('P5 links the estimates once when the organization published', (
    tester,
  ) async {
    await _open(tester, const Size(390, 844), '/event/$_event');

    expect(find.text('Agora no recinto'), findsOneWidget);
    expect(find.text('Estimativas de participantes · 2'), findsOneWidget);
  });

  testWidgets('P5 hides the estimates offline', (tester) async {
    final store = await _open(
      tester,
      const Size(390, 844),
      '/event/$_event',
      events: _Events(published: false),
    );
    store.setOffline(true);
    await tester.pumpAndSettle();

    expect(find.text('Lotação e filas'), findsOneWidget);
    expect(find.textContaining('Estimativas de participantes'), findsNothing);
  });

  for (final size in [const Size(390, 844), const Size(1440, 900)]) {
    testWidgets(
      'P5 meets the accessibility guidelines with estimates at $size',
      (tester) async {
        final semantics = tester.ensureSemantics();
        await _open(tester, size, '/event/$_event');
        await _expectAccessible(tester);
        semantics.dispose();
      },
    );

    testWidgets('P5 shows the estimates before the organization publishes '
        'anything at $size', (tester) async {
      final semantics = tester.ensureSemantics();
      await _open(
        tester,
        size,
        '/event/$_event',
        events: _Events(published: false),
      );

      expect(find.text('Lotação e filas por publicar'), findsOneWidget);
      expect(
        find.textContaining('A organização ainda não publicou a lotação'),
        findsOneWidget,
      );
      expect(find.text('Agora no recinto'), findsNothing);
      await _expectAccessible(tester);

      // On a phone the estimates are behind a link; on a computer, a panel.
      final label = find.textContaining('Estimativas de participantes');
      expect(label, findsOneWidget);
      if (size.width < 600) {
        expect(find.text('Estimativas de participantes · 3'), findsOneWidget);
        await tester.ensureVisible(label);
        await tester.pumpAndSettle();
        await tester.tap(label);
        await tester.pumpAndSettle();
      }
      expect(find.text('Fila na Porta C · 15 min'), findsOneWidget);
      expect(find.text('Problema reportado no recinto'), findsOneWidget);
      expect(
        find.textContaining('Podem não refletir a realidade'),
        findsWidgets,
      );
      semantics.dispose();
    });

    testWidgets('P5 keeps the plain notice without estimates at $size', (
      tester,
    ) async {
      await _open(
        tester,
        size,
        '/event/$_event',
        events: _Events(published: false, estimated: false),
      );

      expect(find.text('Ainda sem informação do recinto'), findsOneWidget);
      expect(find.textContaining('Estimativas de participantes'), findsNothing);
    });

    testWidgets('P14 shows the estimates with their confidence in text and '
        'meets the accessibility guidelines at $size', (tester) async {
      final semantics = tester.ensureSemantics();
      await _open(tester, size, '/event/$_event/estimates');

      expect(find.text('Fila na Porta C · 15 min'), findsOneWidget);
      expect(find.text('Problema reportado no recinto'), findsOneWidget);
      expect(find.text('Confiança média'), findsOneWidget);
      expect(find.text('Confiança alta'), findsOneWidget);
      expect(find.text('5 confirmaram · 1 negou'), findsNWidgets(2));
      expect(
        find.textContaining('Podem não refletir a realidade'),
        findsWidgets,
      );
      // The organization's crowd level is current, so its estimate is hidden.
      expect(find.text('Lotação lotado'), findsNothing);
      await _expectAccessible(tester);

      semantics.dispose();
    });
  }
}
