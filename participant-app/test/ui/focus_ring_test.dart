import 'package:crowded/ui/ui.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  final ring = find.descendant(
    of: find.byType(AppFocusRing),
    matching: find.byType(Positioned),
  );

  Future<void> show(WidgetTester tester, List<Widget> children) async {
    await tester.pumpWidget(
      MaterialApp(
        builder: (_, child) => AppFocusRing(child: child!),
        home: Scaffold(body: Column(children: children)),
      ),
    );
  }

  testWidgets('the ring follows the keyboard focus and leaves on a touch', (
    tester,
  ) async {
    addTearDown(
      () => FocusManager.instance.highlightStrategy =
          FocusHighlightStrategy.automatic,
    );
    await show(tester, [
      AppButton(label: 'Primeiro', onPressed: () {}),
      AppButton(label: 'Segundo', onPressed: () {}),
    ]);
    expect(ring, findsNothing);

    for (final label in ['Primeiro', 'Segundo']) {
      await tester.sendKeyEvent(LogicalKeyboardKey.tab);
      await tester.pumpAndSettle();
      expect(
        tester.getRect(ring).contains(tester.getCenter(find.text(label))),
        isTrue,
      );
    }

    await tester.tap(find.text('Primeiro'));
    await tester.pumpAndSettle();
    expect(ring, findsNothing);
  });

  testWidgets('a text field shows only its own border', (tester) async {
    await show(tester, [const AppTextField(label: 'Email')]);
    await tester.sendKeyEvent(LogicalKeyboardKey.tab);
    await tester.pumpAndSettle();
    expect(FocusManager.instance.primaryFocus?.context, isNotNull);
    expect(ring, findsNothing);
  });
}
