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
final _now = DateTime(2026, 11, 18, 15);

/// The WCAG 2.1 AA checks Flutter can run: every tap target has a label, and
/// text has enough contrast.
Future<void> _expectAccessible(WidgetTester tester) async {
  await expectLater(tester, meetsGuideline(labeledTapTargetGuideline));
  await expectLater(tester, meetsGuideline(textContrastGuideline));
}

/// Core's connections: one public event, and a removal that fails.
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
          start: DateTime(2026, 12, 3, 20),
          art: const EventArt(Color(0xFF3C50AA), Color(0xFF14142D)),
          joinedWithAccessCode: true,
        ),
        connectionId: 'c-1',
      ),
    ],
    syncedAt: _now,
  );

  @override
  Future<void> remove(String connectionId) async =>
      throw const ConnectionsApiException('NETWORK');
}

class _Events implements EventsApi {
  @override
  Future<List<Survey>> surveys(String eventId) async => const [];

  @override
  Future<String> answerSurvey(String surveyId, String answer) async => answer;

  @override
  Future<EventPage> page(String eventId) async => eventPageFromJson({
    'id': eventId,
    'name': 'Arraial',
    'status': 'SCHEDULED',
    'startDateTime': '2026-12-03T20:00:00Z',
    'venue': {'name': 'Fontainhas', 'district': 'Porto'},
    'organization': {'id': 'o-1', 'name': 'Arraiais do Porto'},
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

Future<void> _openEvent(WidgetTester tester, Size size) async {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final store = AppStore(
    clock: () => _now,
    notifications: _QuietNotifications(),
    events: _Events(),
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
  await tester.pumpWidget(
    CrowdedApp(store: store, initialLocation: '/event/$_event'),
  );
  await tester.pumpAndSettle();
}

/// "Mais opções" on a phone, the "Sair do evento" button on a wide screen.
Future<void> _openLeaveSheet(WidgetTester tester) async {
  final more = find.bySemanticsLabel('Mais opções');
  if (more.evaluate().isNotEmpty) {
    await tester.tap(more);
  } else {
    await tester.tap(find.text('Sair do evento').first);
  }
  await tester.pumpAndSettle();
}

void main() {
  for (final size in [const Size(390, 844), const Size(1440, 900)]) {
    testWidgets('P5 leave sheet and its error meet the accessibility '
        'guidelines at $size', (tester) async {
      final semantics = tester.ensureSemantics();
      await _openEvent(tester, size);
      await _expectAccessible(tester);

      // The sheet that asks to leave the event.
      await _openLeaveSheet(tester);
      expect(find.text('Cancelar'), findsOneWidget);
      await _expectAccessible(tester);

      // Core cannot be reached: the event stays and the message says so.
      await tester.tap(find.text('Sair do evento').last);
      await tester.pumpAndSettle();
      expect(find.textContaining('Não foi possível remover'), findsOneWidget);
      await _expectAccessible(tester);

      semantics.dispose();
    });
  }
}
