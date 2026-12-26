import 'dart:io';
import 'dart:ui' show Tristate;

import 'package:crowded/app.dart';
import 'package:crowded/data/app_store.dart';
import 'package:crowded/ui/ui.dart';
import 'package:flutter/semantics.dart';
import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/offline_fakes.dart';

/// Every page of the participant's principal journeys, on demo data.
const _pages = [
  // Sign in and connect to an event.
  '/sign-in',
  '/events',
  '/import',
  '/import/code',
  '/import/added',
  '/import/error/no-qr',
  '/import/error/not-on-crowded',
  '/import/error/other-account',
  '/access-code',
  // Get notified of changes.
  '/notifications',
  '/account/notifications',
  '/event/a-tempestade',
  '/event/a-tempestade/history',
  '/event/a-tempestade/change/tempestade-date',
  // Check conditions and decide.
  '/event/festival-margens',
  '/event/jazz-no-parque',
  '/event/feira-medieval',
  '/event/nao-existe',
  '/event/festival-margens/code',
  '/event/festival-margens/directions',
  '/event/festival-margens/estimates',
  '/event/festival-margens/requests',
  '/disconnected/mercado-outono',
  // Report, confirm and be recognized.
  '/report',
  '/event/festival-margens/report',
  '/event/festival-margens/report-result?status=sent',
  '/event/festival-margens/report-result?status=away',
  '/recognition/r-agua',
  '/account',
  '/account/contributions',
  '/account/location',
  '/account/delete',
];

/// The app's own font: the test font is wider, so it would report text that
/// does not fit when it does.
Future<void> _loadInter() async {
  final loader = FontLoader('Inter');
  for (final weight in ['Regular', 'Medium', 'SemiBold', 'Bold']) {
    final bytes = File('assets/fonts/inter/Inter-$weight.ttf').readAsBytes();
    loader.addFont(bytes.then(ByteData.sublistView));
  }
  await loader.load();
}

/// How much larger than the phone the pages are drawn. The contrast check reads
/// the colours from the drawn pixels, and at the real size the strokes of small
/// text are so thin that some systems only draw them blended with the background.
const _zoom = 3.0;

/// The [app] laid out on a phone of [size], drawn [_zoom] times larger.
Widget _zoomed(Size size, Widget app) => FittedBox(
  child: SizedBox.fromSize(
    size: size,
    child: Builder(
      builder: (context) => MediaQuery(
        data: MediaQuery.of(context).copyWith(size: size),
        child: app,
      ),
    ),
  ),
);

/// What a screen reader or a keyboard could not use on the page: no heading,
/// text fields without a name, and enabled buttons and links that cannot be
/// activated or never get the focus.
List<String> _unusableControls(WidgetTester tester) {
  final problems = <String>[];
  var headings = 0;
  void visit(SemanticsNode node) {
    final data = node.getSemanticsData();
    final flags = data.flagsCollection;
    final name = data.label.split('\n').first;
    if (flags.isHeader && node.childrenCount == 0) headings++;
    if (flags.isTextField && data.label.isEmpty) {
      problems.add('text field without a name');
    }
    if ((flags.isButton || flags.isLink) &&
        flags.isEnabled != Tristate.isFalse) {
      if (!data.hasAction(SemanticsAction.tap)) {
        problems.add('"$name" cannot be activated');
      } else if (flags.isFocused == Tristate.none) {
        problems.add('"$name" never gets the focus');
      }
    }
    node.visitChildren((child) {
      visit(child);
      return true;
    });
  }

  visit(
    tester.binding.renderViews.first.owner!.semanticsOwner!.rootSemanticsNode!,
  );
  // A page with only a message ('Este evento não existe') has nothing to head.
  final onlyMessage = find.byType(AppErrorState).evaluate().isNotEmpty;
  if (headings == 0 && !onlyMessage) problems.add('no heading');
  return problems;
}

void main() {
  setUpAll(_loadInter);

  for (final (name, size, textScale) in [
    ('a 375 px phone', const Size(375, 812), 1.0),
    // WCAG 1.4.4: text up to 200% without losing content.
    ('a 375 px phone with text at 200%', const Size(375, 812), 2.0),
    // WCAG 1.4.10: no scrolling in two directions at 320 px.
    ('a 320 px phone', const Size(320, 568), 1.0),
  ]) {
    for (final page in _pages) {
      testWidgets('$page meets the accessibility guidelines on $name', (
        tester,
      ) async {
        final semantics = tester.ensureSemantics();
        tester.view.physicalSize = size * _zoom;
        tester.view.devicePixelRatio = 1;
        tester.platformDispatcher.textScaleFactorTestValue = textScale;
        addTearDown(tester.view.reset);
        addTearDown(tester.platformDispatcher.clearAllTestValues);
        final store = AppStore(
          clock: () => DateTime(2026, 10, 17, 15),
          notifications: QuietNotifications(),
          events: PagesApi(),
          session: page == '/sign-in' ? null : participant,
        );

        // Demo imports, so these pages show a ticket.
        if (page == '/import/code') {
          await store.importImage(Uint8List(0), 'bilhete.jpg');
        }
        if (page == '/import/added') {
          await store.importPdf(Uint8List(0), 'bilhete.pdf');
        }

        // Content that does not fit throws, which fails the test.
        await tester.pumpWidget(
          _zoomed(size, CrowdedApp(store: store, initialLocation: page)),
        );
        await tester.pumpAndSettle();

        await expectLater(tester, meetsGuideline(labeledTapTargetGuideline));
        await expectLater(tester, meetsGuideline(textContrastGuideline));
        expect(_unusableControls(tester), isEmpty);
        semantics.dispose();
      });
    }
  }

  testWidgets('the picture beside the desktop sign-in fills the height', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(1440, 900);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      CrowdedApp(
        store: AppStore(
          clock: () => DateTime(2026, 10, 17, 15),
          notifications: QuietNotifications(),
          events: PagesApi(),
        ),
        initialLocation: '/sign-in',
      ),
    );
    await tester.pumpAndSettle();

    // The logo at the top and the tagline at the bottom.
    expect(tester.getTopLeft(find.text('Crowded')).dy, lessThan(100));
    expect(
      tester.getBottomLeft(find.textContaining('Sabe o que')).dy,
      greaterThan(800),
    );
  });
}
