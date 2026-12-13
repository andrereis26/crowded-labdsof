import 'package:crowded/app.dart';
import 'package:crowded/data/app_store.dart';
import 'package:crowded/data/routing_api.dart';
import 'package:crowded/data/transport_api.dart';
import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/directions_fakes.dart';
import '../support/offline_fakes.dart';

final _now = DateTime(2026, 12, 3, 18);

/// Everything the page talks to, so a test can change what each says.
class _Setup {
  _Setup({bool withLocation = true})
    : pages = VenuePages(withLocation: withLocation),
      transport = FakeTransport(nearbyTransport(_now)),
      routing = FakeRouting(),
      location = FakeLocation();

  final VenuePages pages;
  final FakeTransport transport;
  final FakeRouting routing;
  final FakeLocation location;
  final opened = <Uri>[];
  TileProvider tiles = PendingTiles();

  AppStore store() => AppStore(
    clock: () => _now,
    notifications: QuietNotifications(),
    events: pages,
    session: participant,
    transport: transport,
    routing: routing,
    deviceLocation: location,
    mapTiles: tiles,
    openUrl: (url) async {
      opened.add(url);
      return true;
    },
  );
}

Future<void> _show(WidgetTester tester, Size size, AppStore store) async {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  await tester.pumpWidget(
    CrowdedApp(store: store, initialLocation: '/event/$venueEvent/directions'),
  );
  await tester.pumpAndSettle();
}

Future<void> _tapRoute(WidgetTester tester) async {
  final button = find.text('Ver o caminho desde onde estou');
  await tester.ensureVisible(button);
  await tester.pumpAndSettle();
  await tester.tap(button);
  await tester.pumpAndSettle();
}

void main() {
  const sizes = {'390x844': Size(390, 844), '1440x900': Size(1440, 900)};

  for (final MapEntry(key: name, value: size) in sizes.entries) {
    group('how to get there at $name', () {
      testWidgets('shows the map, the address and the operator\'s arrivals', (
        tester,
      ) async {
        final setup = _Setup();
        await _show(tester, size, setup.store());

        expect(find.byType(FlutterMap), findsOneWidget);
        expect(find.text('© OpenStreetMap'), findsOneWidget);
        expect(find.text('Praça do Comércio'), findsWidgets);
        expect(
          find.textContaining('Praça do Comércio, 1100-148 Lisboa'),
          findsOneWidget,
        );
        expect(find.textContaining('portas abrem às 19:00'), findsOneWidget);
        expect(find.text('Autocarro 3708'), findsOneWidget);
        expect(
          find.textContaining('para Costa da Caparica (Terminal) · 18:05'),
          findsOneWidget,
        );
        expect(find.text('em 5 min'), findsOneWidget);
        expect(
          find.text(
            'Fonte: Carris Metropolitana (horários GTFS) · atualizado '
            'agora',
          ),
          findsOneWidget,
        );
        // The route needs consent: nothing asked the device yet.
        expect(setup.location.calls, 0);
        expect(find.text('A pé'), findsNothing);
      });

      testWidgets('marks a line the operator reports as disrupted', (
        tester,
      ) async {
        await _show(tester, size, _Setup().store());

        expect(find.text('Autocarro 1528'), findsOneWidget);
        expect(find.text('Perturbação'), findsOneWidget);
        expect(
          find.textContaining('1528 | Alteração de Horário · próximo às 18:09'),
          findsOneWidget,
        );
      });

      testWidgets('draws the route only after the participant agrees', (
        tester,
      ) async {
        final setup = _Setup();
        await _show(tester, size, setup.store());

        await _tapRoute(tester);
        expect(find.text('Ver o caminho até ao recinto'), findsOneWidget);
        expect(find.textContaining('Não a guardamos'), findsOneWidget);
        await tester.tap(find.text('Agora não'));
        await tester.pumpAndSettle();
        expect(setup.location.calls, 0);
        expect(setup.routing.asked, isEmpty);

        await _tapRoute(tester);
        await tester.tap(find.text('Permitir localização'));
        await tester.pumpAndSettle();

        expect(setup.location.calls, 1);
        expect(setup.routing.asked.map((r) => r.$3), [
          TravelMode.walk,
          TravelMode.car,
        ]);
        expect(setup.routing.asked.first.$2, venuePoint);
        expect(find.text('A pé'), findsOneWidget);
        expect(find.text('1,8 km'), findsOneWidget);
        expect(find.text('24 min'), findsOneWidget);
        expect(find.text('Carro ou TVDE'), findsOneWidget);
        expect(find.text('5 min'), findsOneWidget);
        expect(find.byType(PolylineLayer), findsOneWidget);
        // Allowed once: the button is gone.
        expect(find.text('Ver o caminho desde onde estou'), findsNothing);
      });

      testWidgets('does not ask again once the participant allowed it', (
        tester,
      ) async {
        final setup = _Setup();
        final store = setup.store()..allowDirectionsLocation();
        await _show(tester, size, store);

        await _tapRoute(tester);

        expect(find.text('Permitir localização'), findsNothing);
        expect(setup.location.calls, 1);
        expect(find.text('A pé'), findsOneWidget);
      });

      testWidgets('asks again when the location was only allowed to confirm '
          'presence', (tester) async {
        final setup = _Setup();
        final store = setup.store()..allowLocation();
        await _show(tester, size, store);

        await _tapRoute(tester);

        expect(find.text('Ver o caminho até ao recinto'), findsOneWidget);
        expect(setup.location.calls, 0);
      });

      testWidgets('says so when the device gives no position', (tester) async {
        final setup = _Setup();
        setup.location.position = null;
        await _show(tester, size, setup.store());

        await _tapRoute(tester);
        await tester.tap(find.text('Permitir localização'));
        await tester.pumpAndSettle();

        expect(find.text('Sem localização'), findsOneWidget);
        expect(setup.routing.asked, isEmpty);
        // The venue and the arrivals stay, and they can try again.
        expect(find.text('Autocarro 3708'), findsOneWidget);
        expect(find.text('Ver o caminho desde onde estou'), findsOneWidget);
      });

      testWidgets('keeps the arrivals when the route fails', (tester) async {
        final setup = _Setup();
        setup.routing.failWith = 'UNAVAILABLE';
        await _show(tester, size, setup.store());

        await _tapRoute(tester);
        await tester.tap(find.text('Permitir localização'));
        await tester.pumpAndSettle();

        expect(find.text('Percurso indisponível'), findsOneWidget);
        expect(
          find.text('Os dados em direto não estão disponíveis.'),
          findsOneWidget,
        );
        expect(find.text('Autocarro 3708'), findsOneWidget);
        expect(find.text('A pé'), findsNothing);

        // They can ask again, without the consent sheet.
        setup.routing.failWith = null;
        await _tapRoute(tester);
        expect(find.text('Permitir localização'), findsNothing);
        expect(find.text('Percurso indisponível'), findsNothing);
        expect(find.text('A pé'), findsOneWidget);
      });

      testWidgets('shows the route that could be had when the other fails', (
        tester,
      ) async {
        final setup = _Setup();
        setup.routing.failing.add(TravelMode.walk);
        await _show(tester, size, setup.store());

        await _tapRoute(tester);
        await tester.tap(find.text('Permitir localização'));
        await tester.pumpAndSettle();

        expect(find.text('Percurso indisponível'), findsNothing);
        expect(find.text('A pé'), findsNothing);
        expect(find.text('Carro ou TVDE'), findsOneWidget);
        expect(find.byType(PolylineLayer), findsOneWidget);
      });

      testWidgets('shows the address and says live data is unavailable when '
          'the feed fails', (tester) async {
        final setup = _Setup();
        setup.transport.failWith = 'UNAVAILABLE';
        await _show(tester, size, setup.store());

        expect(find.text('Transportes indisponíveis'), findsOneWidget);
        expect(
          find.textContaining('Os dados em direto não estão disponíveis.'),
          findsOneWidget,
        );
        expect(
          find.textContaining('Praça do Comércio, 1100-148 Lisboa'),
          findsOneWidget,
        );
        // The map is still there.
        expect(find.byType(FlutterMap), findsOneWidget);

        setup.transport.failWith = null;
        await tester.tap(find.text('Tentar de novo'));
        await tester.pumpAndSettle();
        expect(find.text('Autocarro 3708'), findsOneWidget);
      });

      testWidgets('keeps the last arrivals, marked out of date, when a later '
          'answer fails', (tester) async {
        final setup = _Setup();
        final store = setup.store();
        await _show(tester, size, store);
        expect(find.text('Autocarro 3708'), findsOneWidget);

        setup.transport.failWith = 'INVALID';
        await tester.pumpWidget(const SizedBox());
        await _show(tester, size, store);

        expect(find.text('Autocarro 3708'), findsOneWidget);
        expect(find.text('Transportes desatualizados'), findsOneWidget);
        expect(find.text('Desatualizado'), findsOneWidget);

        // Trying again, with the operator back, clears the warning.
        setup.transport.failWith = null;
        await tester.ensureVisible(find.text('Tentar de novo'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Tentar de novo'));
        await tester.pumpAndSettle();
        expect(find.text('Transportes desatualizados'), findsNothing);
        expect(find.text('Autocarro 3708'), findsOneWidget);
      });

      testWidgets('shows the address and the message when the map '
          'provider fails', (tester) async {
        final setup = _Setup()..tiles = FailingTiles();
        await _show(tester, size, setup.store());

        expect(find.byType(FlutterMap), findsNothing);
        expect(find.text('Mapa indisponível'), findsOneWidget);
        expect(
          find.textContaining('Os dados em direto não estão disponíveis.'),
          findsWidgets,
        );
        expect(
          find.textContaining('Praça do Comércio, 1100-148 Lisboa'),
          findsOneWidget,
        );
        // The arrivals and the route do not depend on the map.
        expect(find.text('Autocarro 3708'), findsOneWidget);
        expect(find.text('Ver o caminho desde onde estou'), findsOneWidget);
      });

      testWidgets('leaves out the arrivals that already happened', (
        tester,
      ) async {
        final setup = _Setup();
        // An answer read ten minutes ago: one bus of 3708 and the only one
        // of 1528 have gone since.
        setup.transport.answer = nearbyTransport(
          _now.subtract(const Duration(minutes: 10)),
        );
        await _show(tester, size, setup.store());

        expect(find.text('Autocarro 3708'), findsOneWidget);
        expect(find.text('em 10 min'), findsOneWidget);
        expect(find.text('Autocarro 1528'), findsNothing);
      });

      testWidgets('says the operator has no stop near the venue', (
        tester,
      ) async {
        final setup = _Setup();
        setup.transport.answer = NearbyTransport(
          operator: 'Carris Metropolitana',
          lines: const [],
          updatedAt: _now,
        );
        await _show(tester, size, setup.store());

        expect(find.text('Sem paragens perto do recinto'), findsOneWidget);
        expect(find.byType(FlutterMap), findsOneWidget);
      });

      testWidgets('shows only the address when Core has no coordinates', (
        tester,
      ) async {
        final setup = _Setup(withLocation: false);
        await _show(tester, size, setup.store());

        expect(find.byType(FlutterMap), findsNothing);
        expect(
          find.textContaining('Praça do Comércio, 1100-148 Lisboa'),
          findsOneWidget,
        );
        expect(find.text('Mapa indisponível'), findsOneWidget);
        expect(find.text('Sem informação de transportes'), findsOneWidget);
        expect(setup.transport.calls, 0);
        expect(find.text('Abrir no mapa'), findsNothing);
      });

      testWidgets('opens the venue in OpenStreetMap', (tester) async {
        final setup = _Setup();
        await _show(tester, size, setup.store());

        final button = find.text('Abrir no mapa');
        await tester.ensureVisible(button);
        await tester.pumpAndSettle();
        await tester.tap(button);
        await tester.pumpAndSettle();

        expect(setup.opened.single.host, 'www.openstreetmap.org');
        expect(setup.opened.single.queryParameters['mlat'], '38.7075');
        expect(setup.opened.single.queryParameters['mlon'], '-9.1364');
      });
    });
  }
}
