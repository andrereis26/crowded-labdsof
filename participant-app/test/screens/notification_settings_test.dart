import 'dart:async';

import 'package:crowded/app.dart';
import 'package:crowded/data/app_store.dart';
import 'package:crowded/data/auth_api.dart';
import 'package:crowded/data/connections_api.dart';
import 'package:crowded/data/models.dart';
import 'package:crowded/data/notification_settings_api.dart';
import 'package:crowded/data/notifications_api.dart';
import 'package:crowded/screens/account/account_layout.dart';
import 'package:crowded/screens/shared/notification_settings.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

final _now = DateTime(2026, 11, 18, 15);

class _QuietNotificationsApi implements NotificationsApi {
  @override
  Future<NotificationPage> list() async =>
      const NotificationPage(notifications: [], unread: 0);

  @override
  Future<void> markRead(String notificationId) async {}

  @override
  Stream<LiveEvent> live() => StreamController<LiveEvent>().stream;
}

/// Core's list with one public event, joined with its access code.
class _OneEvent implements ConnectionsApi {
  static final arraial = Event(
    id: 'e-3',
    name: 'Arraial de São João',
    venue: 'Fontainhas',
    city: '',
    start: DateTime(2026, 12, 3, 20),
    art: const EventArt(Color(0xFF3C50AA), Color(0xFF14142D)),
    joinedWithAccessCode: true,
  );

  @override
  Future<JoinedEvent> joinWithAccessCode(String accessCode) =>
      throw UnimplementedError();

  @override
  Future<MyConnections> myConnections() async => MyConnections(
    events: [ConnectedEvent(event: arraial, connectionId: 'c-3')],
    syncedAt: _now,
  );

  @override
  Future<void> remove(String connectionId) async {}
}

/// Notifications' settings: what it answers, and the changes it got.
class _Settings implements NotificationSettingsApi {
  _Settings(this.stored);

  NotificationSettings stored;
  final changes = <(NotificationKind, bool, String?)>[];
  bool refuse = false;

  @override
  Future<NotificationSettings> read() async => stored.copy();

  @override
  Future<void> change(
    NotificationKind kind, {
    required bool enabled,
    String? connectionId,
  }) async {
    if (refuse) throw const NotificationsException('NETWORK');
    changes.add((kind, enabled, connectionId));
  }
}

Future<AppStore> _pump(WidgetTester tester, _Settings settings) async {
  tester.view.physicalSize = const Size(390, 1600);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final store = AppStore(
    clock: () => _now,
    notifications: _QuietNotificationsApi(),
    session: const AuthSession(
      accessToken: 'token-123',
      userId: 'u-1',
      role: 'PARTICIPANT',
      email: 'ana@crowded.test',
    ),
    connectionsApi: _OneEvent(),
    settingsApi: settings,
  );
  await store.refreshConnections();
  await tester.pumpWidget(
    CrowdedApp(store: store, initialLocation: '/account/notifications'),
  );
  await tester.pumpAndSettle();
  return store;
}

Finder _tile(String title, {Finder? within}) {
  final tile = find.widgetWithText(PreferenceSwitchTile, title);
  return within == null ? tile : find.descendant(of: within, matching: tile);
}

bool _isOn(WidgetTester tester, String title, {Finder? within}) => tester
    .widget<Switch>(
      find.descendant(
        of: _tile(title, within: within),
        matching: find.byType(Switch),
      ),
    )
    .value;

Future<void> _tap(WidgetTester tester, Finder finder) async {
  await tester.ensureVisible(finder);
  await tester.pumpAndSettle();
  await tester.tap(finder);
  await tester.pumpAndSettle();
}

void main() {
  const types = [
    'Alterações oficiais',
    'Alertas da organização',
    'Avisos meteorológicos',
    'Reconhecimentos',
    'Inquéritos da organização',
    'Pedidos de confirmação',
    'Atualizações dos reportes',
  ];

  testWidgets('C2 shows every type with the settings from Notifications', (
    tester,
  ) async {
    await _pump(
      tester,
      _Settings(
        NotificationSettings(overall: {NotificationKind.weather: false}),
      ),
    );

    for (final title in types) {
      expect(
        _isOn(tester, title),
        title != 'Avisos meteorológicos',
        reason: title,
      );
    }
    expect(find.text('Arraial de São João'), findsOneWidget);
    expect(find.text('Predefinição'), findsOneWidget);
  });

  testWidgets('C2 saves a type turned off for every event', (tester) async {
    final settings = _Settings(NotificationSettings());
    final store = await _pump(tester, settings);

    await _tap(tester, _tile('Reconhecimentos'));

    expect(settings.changes, [(NotificationKind.recognition, false, null)]);
    expect(
      store.notificationSettings.isOn(NotificationKind.recognition),
      false,
    );
    expect(_isOn(tester, 'Reconhecimentos'), isFalse);
  });

  testWidgets('C2 turns official changes off only once confirmed', (
    tester,
  ) async {
    final settings = _Settings(NotificationSettings());
    await _pump(tester, settings);

    await _tap(tester, _tile('Alterações oficiais'));
    expect(find.text('Desligar alterações oficiais?'), findsOneWidget);
    expect(
      find.textContaining('cancelamentos ou instruções de segurança'),
      findsOneWidget,
    );
    await _tap(tester, find.text('Cancelar'));
    expect(settings.changes, isEmpty);
    expect(_isOn(tester, 'Alterações oficiais'), isTrue);

    await _tap(tester, _tile('Alertas da organização'));
    expect(find.text('Desligar alertas da organização?'), findsOneWidget);
    await _tap(tester, find.text('Desligar'));
    expect(settings.changes, [(NotificationKind.alert, false, null)]);
    expect(_isOn(tester, 'Alertas da organização'), isFalse);
  });

  testWidgets('C2 turning a type back on needs no confirmation', (
    tester,
  ) async {
    final settings = _Settings(
      NotificationSettings(overall: {NotificationKind.officialChange: false}),
    );
    await _pump(tester, settings);

    await _tap(tester, _tile('Alterações oficiais'));

    expect(settings.changes, [(NotificationKind.officialChange, true, null)]);
  });

  testWidgets('an event starts from the overall settings and keeps its own '
      'choice', (tester) async {
    final settings = _Settings(
      NotificationSettings(overall: {NotificationKind.weather: false}),
    );
    final store = await _pump(tester, settings);
    await _tap(tester, find.text('Arraial de São João'));
    final sheet = find.byType(BottomSheet);

    expect(_isOn(tester, 'Avisos meteorológicos', within: sheet), isFalse);
    expect(_isOn(tester, 'Reconhecimentos', within: sheet), isTrue);

    await _tap(tester, _tile('Avisos meteorológicos', within: sheet));
    expect(settings.changes, [(NotificationKind.weather, true, 'c-3')]);
    expect(eventNotificationSummary(store.notificationSettings, 'e-3'), 'Tudo');

    await _tap(tester, _tile('Alterações oficiais', within: sheet));
    expect(find.text('Desligar alterações oficiais?'), findsOneWidget);
    await _tap(tester, find.text('Desligar'));
    expect(settings.changes.last, (
      NotificationKind.officialChange,
      false,
      'c-3',
    ));

    expect(
      eventNotificationSummary(store.notificationSettings, 'e-3'),
      'Personalizado',
    );
    // Overall changes leave the event's own choices alone.
    await store.changeNotificationSetting(
      NotificationKind.weather,
      enabled: false,
    );
    expect(
      store.notificationSettings.isOnFor('e-3', NotificationKind.weather),
      isTrue,
    );
    expect(
      store.notificationSettings.isOnFor('e-3', NotificationKind.recognition),
      isTrue,
    );
  });

  testWidgets('a change Notifications refuses is undone and explained', (
    tester,
  ) async {
    final settings = _Settings(NotificationSettings())..refuse = true;
    final store = await _pump(tester, settings);

    await _tap(tester, _tile('Reconhecimentos'));

    expect(store.notificationSettings.isOn(NotificationKind.recognition), true);
    expect(_isOn(tester, 'Reconhecimentos'), isTrue);
    expect(
      find.text('Não foi possível guardar a alteração. Tenta de novo.'),
      findsOneWidget,
    );
  });
}
