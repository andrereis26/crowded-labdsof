import 'package:crowded/app.dart';
import 'package:crowded/data/app_store.dart';
import 'package:crowded/ui/ui.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/offline_fakes.dart';

void main() {
  late FakeAuth auth;
  late MemoryOfflineCache cache;
  late AppStore store;

  Future<void> open(
    WidgetTester tester, [
    Size size = const Size(390, 1100),
  ]) async {
    tester.view.physicalSize = size;
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    auth = FakeAuth();
    cache = MemoryOfflineCache();
    store = AppStore(
      auth: auth,
      notifications: QuietNotifications(),
      session: participant,
      offlineCache: cache,
    )..locationAllowed = true;
    await tester.pumpWidget(
      CrowdedApp(store: store, initialLocation: '/account/delete'),
    );
    await tester.pumpAndSettle();
  }

  Future<void> confirm(WidgetTester tester, String password) async {
    await tester.enterText(find.byType(TextField).at(0), 'APAGAR');
    await tester.enterText(find.byType(TextField).at(1), password);
    await tester.pumpAndSettle();
    final button = find.widgetWithText(
      AppButton,
      'Apagar conta definitivamente',
    );
    await tester.ensureVisible(button);
    await tester.pumpAndSettle();
    await tester.tap(button);
    await tester.pumpAndSettle();
  }

  testWidgets('deletes the account in Core and what the device kept', (
    tester,
  ) async {
    await open(tester);
    expect(find.text('Esta ação não pode ser desfeita'), findsOneWidget);

    await confirm(tester, 'Certa-1!'); // ggignore

    expect(auth.deletions, ['Certa-1!']); // ggignore
    expect(store.signedIn, isFalse);
    expect(store.locationAllowed, isFalse);
    expect(find.text('A tua conta foi apagada.'), findsOneWidget);
  });

  for (final (code, message) in [
    ('WRONG_PASSWORD', 'A palavra-passe está errada.'),
    (
      'RATE_LIMITED',
      'Demasiadas tentativas. Tenta novamente daqui a alguns minutos.',
    ),
    ('HTTP_503', 'Não foi possível apagar a conta agora. Tenta novamente.'),
  ]) {
    testWidgets('keeps the account and says why after $code', (tester) async {
      await open(tester);
      auth.deletionRefusal = code;

      await confirm(tester, 'errada'); // ggignore

      expect(find.text(message), findsOneWidget);
      expect(store.signedIn, isTrue);
      expect(store.tickets, isNotEmpty);

      // Trying again works.
      auth.deletionRefusal = null;
      await confirm(tester, 'Certa-1!'); // ggignore
      expect(store.signedIn, isFalse);
    });
  }

  testWidgets('is accessible, with its error message', (tester) async {
    final semantics = tester.ensureSemantics();
    await open(tester);
    auth.deletionRefusal = 'WRONG_PASSWORD';
    await confirm(tester, 'errada'); // ggignore

    await expectLater(tester, meetsGuideline(labeledTapTargetGuideline));
    await expectLater(tester, meetsGuideline(textContrastGuideline));
    semantics.dispose();
  });
}
