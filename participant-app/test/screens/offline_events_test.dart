import 'package:crowded/app.dart';
import 'package:crowded/data/app_store.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/offline_fakes.dart';

final _now = DateTime(2026, 11, 18, 15);

/// The WCAG 2.1 AA checks Flutter can run: every tap target has a label, and
/// text has enough contrast.
Future<void> _expectAccessible(WidgetTester tester) async {
  await expectLater(tester, meetsGuideline(labeledTapTargetGuideline));
  await expectLater(tester, meetsGuideline(textContrastGuideline));
}

/// The app after Core's list loaded once and Core can no longer be reached.
Future<AppStore> _offlineApp(
  WidgetTester tester,
  Size size,
  String location,
) async {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final api = ListApi();
  final pages = PagesApi();
  final store = AppStore(
    clock: () => _now,
    notifications: QuietNotifications(),
    events: pages,
    session: participant,
    connectionsApi: api,
  );
  await store.refreshConnections();
  api.failWith = 'NETWORK';
  pages.failWith = 'NETWORK';
  await tester.pumpWidget(CrowdedApp(store: store, initialLocation: location));
  await tester.pumpAndSettle();
  return store;
}

void main() {
  const sizes = {'390x844': Size(390, 844), '1440x900': Size(1440, 900)};

  for (final MapEntry(key: name, value: size) in sizes.entries) {
    group('without network at $name', () {
      testWidgets('the list says it is offline and when it was saved', (
        tester,
      ) async {
        await _offlineApp(tester, size, '/events');

        expect(find.text('Sem rede'), findsOneWidget);
        expect(
          find.textContaining('A mostrar o que guardamos'),
          findsOneWidget,
        );
        expect(find.text('Concerto no Coliseu'), findsWidgets);
        expect(find.text('Arraial'), findsWidgets);
        expect(find.text('Tentar de novo'), findsOneWidget);
        await _expectAccessible(tester);
      });

      testWidgets('the event shows its details and when they were saved', (
        tester,
      ) async {
        await _offlineApp(tester, size, '/event/$offlineEvent');

        expect(find.text('Sem rede'), findsOneWidget);
        expect(
          find.textContaining('A mostrar o que guardamos'),
          findsOneWidget,
        );
        expect(find.text('Concerto no Coliseu'), findsWidgets);
        expect(find.textContaining('Coliseu do Porto'), findsWidgets);
        // Date, time, ticket and latest change, as the list saved them.
        expect(find.textContaining('3 DEZ'), findsWidgets);
        expect(find.textContaining('20:00'), findsWidgets);
        expect(find.textContaining('Portas abrem às 19:00'), findsWidgets);
        expect(find.text('B'), findsWidgets);
        expect(find.text('12'), findsWidgets);
        expect(find.textContaining('Hora alterada'), findsWidgets);
        await _expectAccessible(tester);
      });
    });
  }
}
