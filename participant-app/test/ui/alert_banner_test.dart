import 'package:crowded/ui/ui.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

Widget _wrap(Widget child) => MaterialApp(
  theme: AppTheme.light(),
  home: Scaffold(
    body: Padding(padding: const EdgeInsets.all(16), child: child),
  ),
);

const _longDetail =
    'Ondas de noroeste com 8 a 10 metros e período de pico entre 18 e 19 '
    'segundos, que poderão atingir até 18 metros de altura máxima. '
    'Impactos: probabilidade de ocorrência de perturbações severas causadas '
    'por correntes de retorno muito fortes e perigo extremo de arrastamento '
    'para o mar em atividades junto da orla costeira.';

Text _textOf(WidgetTester tester, String text) =>
    tester.widget<Text>(find.text(text));

void main() {
  testWidgets('cuts a long warning and expands it when tapped', (tester) async {
    await tester.binding.setSurfaceSize(const Size(390, 844));
    addTearDown(() => tester.binding.setSurfaceSize(null));
    await tester.pumpWidget(
      _wrap(
        const AlertBanner(
          kind: AlertBannerKind.weatherRed,
          message: 'Agitação Marítima',
          detail: _longDetail,
          origin: 'Fonte: IPMA · emitido às 11:55 · até 15:00',
        ),
      ),
    );

    expect(_textOf(tester, _longDetail).maxLines, 2);
    expect(find.text('Ver mais'), findsOneWidget);

    await tester.tap(find.text('Agitação Marítima'));
    await tester.pump();
    expect(_textOf(tester, _longDetail).maxLines, isNull);
    expect(find.text('Ver menos'), findsOneWidget);

    await tester.tap(find.text('Ver menos'));
    await tester.pump();
    expect(_textOf(tester, _longDetail).maxLines, 2);
  });

  testWidgets('a short alert shows in full, without Ver mais', (tester) async {
    await tester.pumpWidget(
      _wrap(
        const AlertBanner(
          kind: AlertBannerKind.organizationAlert,
          message: 'A Entrada Sul está fechada.',
          origin: 'há 20 min',
        ),
      ),
    );

    expect(find.text('Ver mais'), findsNothing);
    expect(_textOf(tester, 'A Entrada Sul está fechada.').maxLines, 2);
  });

  testWidgets('a banner with its own page keeps opening it', (tester) async {
    var opened = 0;
    await tester.pumpWidget(
      _wrap(
        AlertBanner(
          kind: AlertBannerKind.officialChange,
          message: _longDetail,
          origin: 'Fonte: organização',
          onTap: () => opened++,
        ),
      ),
    );

    expect(find.text('Ver mais'), findsNothing);
    await tester.tap(find.byType(AlertBanner));
    expect(opened, 1);
  });

  testWidgets('the expandable banner meets the accessibility guidelines', (
    tester,
  ) async {
    final handle = tester.ensureSemantics();
    await tester.pumpWidget(
      _wrap(
        const AlertBanner(
          kind: AlertBannerKind.weatherRed,
          message: 'Agitação Marítima',
          detail: _longDetail,
          origin: 'Fonte: IPMA',
        ),
      ),
    );

    await expectLater(tester, meetsGuideline(androidTapTargetGuideline));
    await expectLater(tester, meetsGuideline(labeledTapTargetGuideline));
    await expectLater(tester, meetsGuideline(textContrastGuideline));
    handle.dispose();
  });
}
