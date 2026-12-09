import 'package:crowded/ui/ui.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

Widget _wrap(Widget child, {bool disableAnimations = false}) => MaterialApp(
  home: MediaQuery(
    data: MediaQueryData(disableAnimations: disableAnimations),
    child: Scaffold(body: Center(child: child)),
  ),
);

double _scale(WidgetTester tester) =>
    tester.widget<AnimatedScale>(find.byType(AnimatedScale)).scale;

void main() {
  testWidgets('a pressed button shrinks and comes back on release', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(AppButton(label: 'Seguir', onPressed: () {}, expand: false)),
    );
    final gesture = await tester.startGesture(
      tester.getCenter(find.text('Seguir')),
    );
    await tester.pump();
    expect(_scale(tester), 0.97);

    await gesture.up();
    await tester.pumpAndSettle();
    expect(_scale(tester), 1);
  });

  testWidgets('a disabled button does not react to a press', (tester) async {
    await tester.pumpWidget(
      _wrap(const AppButton(label: 'Seguir', onPressed: null, expand: false)),
    );
    final gesture = await tester.startGesture(
      tester.getCenter(find.text('Seguir')),
    );
    await tester.pump();
    expect(_scale(tester), 1);
    await gesture.cancel();
  });

  testWidgets('motion takes no time when animations are turned off', (
    tester,
  ) async {
    late Duration reduced;
    late Duration normal;
    await tester.pumpWidget(
      _wrap(
        disableAnimations: true,
        Builder(
          builder: (context) {
            reduced = AppMotion.of(context, AppMotion.base);
            return const SizedBox();
          },
        ),
      ),
    );
    await tester.pumpWidget(
      _wrap(
        Builder(
          builder: (context) {
            normal = AppMotion.of(context, AppMotion.base);
            return const SizedBox();
          },
        ),
      ),
    );
    expect(reduced, Duration.zero);
    expect(normal, AppMotion.base);
  });
}
