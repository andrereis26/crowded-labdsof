import 'package:crowded/app.dart';
import 'package:crowded/data/app_store.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/directions_fakes.dart';
import '../support/offline_fakes.dart';

final _now = DateTime(2026, 12, 3, 18);

/// The WCAG 2.1 AA checks Flutter can run: every tap target has a label, and
/// text has enough contrast.
Future<void> _expectAccessible(WidgetTester tester) async {
  await expectLater(tester, meetsGuideline(labeledTapTargetGuideline));
  await expectLater(tester, meetsGuideline(textContrastGuideline));
}

AppStore _store({
  FakeTransport? transport,
  VenuePages? pages,
  TileProviderChoice tiles = TileProviderChoice.pending,
}) => AppStore(
  clock: () => _now,
  notifications: QuietNotifications(),
  events: pages ?? VenuePages(),
  session: participant,
  transport: transport ?? FakeTransport(nearbyTransport(_now)),
  routing: FakeRouting(),
  deviceLocation: FakeLocation(),
  mapTiles: tiles == TileProviderChoice.pending
      ? PendingTiles()
      : FailingTiles(),
  openUrl: (_) async => true,
);

enum TileProviderChoice { pending, failing }

Future<void> _show(WidgetTester tester, Size size, AppStore store) async {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  await tester.pumpWidget(
    CrowdedApp(store: store, initialLocation: '/event/$venueEvent/directions'),
  );
  await tester.pumpAndSettle();
}

void main() {
  for (final size in [const Size(390, 844), const Size(1440, 900)]) {
    testWidgets('P18 meets the accessibility guidelines at $size', (
      tester,
    ) async {
      final semantics = tester.ensureSemantics();
      await _show(tester, size, _store());
      await _expectAccessible(tester);

      // The consent sheet.
      final route = find.text('Ver o caminho desde onde estou');
      await tester.ensureVisible(route);
      await tester.pumpAndSettle();
      await tester.tap(route);
      await tester.pumpAndSettle();
      expect(find.text('Permitir localização'), findsOneWidget);
      await _expectAccessible(tester);

      // With the route.
      await tester.tap(find.text('Permitir localização'));
      await tester.pumpAndSettle();
      expect(find.text('A pé'), findsOneWidget);
      await _expectAccessible(tester);

      semantics.dispose();
    });

    testWidgets('P18 failures meet the accessibility guidelines at $size', (
      tester,
    ) async {
      final semantics = tester.ensureSemantics();

      // The operator and the map fail.
      final transport = FakeTransport(nearbyTransport(_now))
        ..failWith = 'UNAVAILABLE';
      await _show(
        tester,
        size,
        _store(transport: transport, tiles: TileProviderChoice.failing),
      );
      expect(find.text('Transportes indisponíveis'), findsOneWidget);
      expect(find.text('Mapa indisponível'), findsOneWidget);
      await _expectAccessible(tester);

      // No coordinates: only the address.
      await tester.pumpWidget(const SizedBox());
      await _show(tester, size, _store(pages: VenuePages(withLocation: false)));
      expect(find.text('Sem informação de transportes'), findsOneWidget);
      await _expectAccessible(tester);

      semantics.dispose();
    });
  }
}
