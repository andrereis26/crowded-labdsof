import 'package:crowded/app.dart';
import 'package:crowded/data/app_store.dart';
import 'package:crowded/data/report_photo.dart';
import 'package:crowded/data/reports_api.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:latlong2/latlong.dart';

import '../support/offline_fakes.dart';

class _Consents implements ReportsApi {
  final sent = <bool>[];
  bool fails = false;

  @override
  Future<void> setLocationConsent(bool granted) async {
    if (fails) throw const ReportsException('NETWORK');
    sent.add(granted);
  }

  @override
  Future<ReportReceipt> submit(String eventId, ReportDraft draft) =>
      throw UnimplementedError();

  @override
  Future<ConfirmationPrompt> confirmation(String reportId) =>
      throw UnimplementedError();

  @override
  Future<void> answer(String reportId, String answer, LatLng? location) =>
      throw UnimplementedError();

  @override
  Future<List<CoreContribution>> contributions() => throw UnimplementedError();
}

void main() {
  late _Consents consents;
  late AppStore store;

  // On a phone only: in the test font, the desktop side menu's longest
  // label overflows on every account page.
  Future<void> open(WidgetTester tester, Size size) async {
    tester.view.physicalSize = size;
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    consents = _Consents();
    store = AppStore(
      notifications: QuietNotifications(),
      session: participant,
      reportsApi: consents,
      photoPicker: const DevicePhotoPicker(),
    )..locationAllowed = true;
    await tester.pumpWidget(
      CrowdedApp(store: store, initialLocation: '/account/location'),
    );
    await tester.pumpAndSettle();
  }

  testWidgets('withdraws and gives back the location consent', (tester) async {
    await open(tester, const Size(390, 844));

    await tester.tap(find.byType(Switch));
    await tester.pumpAndSettle();

    expect(consents.sent, [false]);
    expect(store.locationAllowed, isFalse);
    expect(find.textContaining('Sem ela'), findsOneWidget);

    await tester.tap(find.byType(Switch));
    await tester.pumpAndSettle();
    expect(consents.sent, [false, true]);
    expect(store.locationAllowed, isTrue);
  });

  testWidgets('keeps the consent when Core cannot store the change', (
    tester,
  ) async {
    await open(tester, const Size(390, 844));
    consents.fails = true;

    await tester.tap(find.byType(Switch));
    await tester.pumpAndSettle();

    expect(store.locationAllowed, isTrue);
    expect(
      find.text('Não foi possível guardar. Tenta de novo.'),
      findsOneWidget,
    );
  });

  testWidgets('the screen is accessible', (tester) async {
    final semantics = tester.ensureSemantics();
    await open(tester, const Size(390, 844));

    await expectLater(tester, meetsGuideline(androidTapTargetGuideline));
    await expectLater(tester, meetsGuideline(labeledTapTargetGuideline));
    await expectLater(tester, meetsGuideline(textContrastGuideline));
    semantics.dispose();
  });
}
