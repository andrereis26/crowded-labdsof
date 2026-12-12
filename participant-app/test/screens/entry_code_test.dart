import 'package:crowded/app.dart';
import 'package:crowded/data/app_store.dart';
import 'package:crowded/screens/event/entry_code_screen.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:qr_flutter/qr_flutter.dart';

import '../support/offline_fakes.dart';

final _now = DateTime(2026, 11, 18, 15);

/// The WCAG 2.1 AA checks Flutter can run: every tap target has a label, and
/// text has enough contrast.
Future<void> _expectAccessible(WidgetTester tester) async {
  await expectLater(tester, meetsGuideline(labeledTapTargetGuideline));
  await expectLater(tester, meetsGuideline(textContrastGuideline));
}

/// P19 for the ticket of Core's list, with its code asked from [codes].
Future<AppStore> _open(
  WidgetTester tester,
  Size size,
  CodesApi codes, {
  bool codeKept = false,
}) async {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final store = AppStore(
    clock: () => _now,
    notifications: QuietNotifications(),
    events: PagesApi(),
    session: participant,
    connectionsApi: ListApi(),
    ticketsApi: codes,
  );
  await store.refreshConnections();
  if (codeKept) {
    await store.loadEntryCode(offlineEvent);
    codes.failWith = 'NETWORK';
  }
  await tester.pumpWidget(
    CrowdedApp(store: store, initialLocation: '/event/$offlineEvent/code'),
  );
  await tester.pumpAndSettle();
  return store;
}

/// On a desktop layout the code waits for the password.
Future<void> _confirm(WidgetTester tester, Size size) async {
  if (size.width < 800) return;
  await tester.enterText(find.byType(TextField), 'teste');
  await tester.tap(find.text('Mostrar código'));
  await tester.pumpAndSettle();
}

void main() {
  const sizes = {'390x844': Size(390, 844), '1440x900': Size(1440, 900)};

  for (final MapEntry(key: name, value: size) in sizes.entries) {
    group('P19 at $name', () {
      testWidgets('draws the QR code of Core without saying it is valid', (
        tester,
      ) async {
        final semantics = tester.ensureSemantics();
        final codes = CodesApi();
        await _open(tester, size, codes);
        await _confirm(tester, size);

        final qr = tester.widget<EntryCodeImage>(find.byType(EntryCodeImage));
        expect(qr.data, 'QR-ABC-4821');
        expect(codes.asked, ['c-ticket']);
        expect(find.text('Ref. •••• 4821'), findsOneWidget);
        expect(
          find.textContaining('QR do bilhete · importado de PDF em'),
          findsOneWidget,
        );
        expect(find.textContaining('válido'), findsNothing);
        expect(find.textContaining('QR-ABC'), findsNothing);
        // A screen reader names the code once, not with the QR code's own
        // label as well.
        expect(find.bySemanticsLabel(RegExp('qr code')), findsNothing);
        await _expectAccessible(tester);
        semantics.dispose();
      });

      testWidgets('shows the kept code without network', (tester) async {
        final semantics = tester.ensureSemantics();
        await _open(tester, size, CodesApi(), codeKept: true);
        await _confirm(tester, size);

        final qr = tester.widget<EntryCodeImage>(find.byType(EntryCodeImage));
        expect(qr.data, 'QR-ABC-4821');
        await _expectAccessible(tester);
        semantics.dispose();
      });

      testWidgets('says so without network and no kept code, then retries', (
        tester,
      ) async {
        final semantics = tester.ensureSemantics();
        final codes = CodesApi()..failWith = 'NETWORK';
        await _open(tester, size, codes);
        await _confirm(tester, size);

        expect(find.byType(QrImageView), findsNothing);
        expect(
          find.text(
            'Sem ligação. Liga-te à rede para ver o código de entrada.',
          ),
          findsOneWidget,
        );
        await _expectAccessible(tester);

        codes.failWith = null;
        await tester.tap(find.text('Tentar de novo'));
        await tester.pumpAndSettle();

        expect(find.byType(QrImageView), findsOneWidget);
        semantics.dispose();
      });

      testWidgets('leaves the page when Core says the ticket is gone', (
        tester,
      ) async {
        final codes = CodesApi(codes: {});
        await _open(tester, size, codes);
        await _confirm(tester, size);

        expect(find.byType(QrImageView), findsNothing);
        expect(
          find.text('Este bilhete já não está na tua conta.'),
          findsOneWidget,
        );
      });
    });
  }
}
