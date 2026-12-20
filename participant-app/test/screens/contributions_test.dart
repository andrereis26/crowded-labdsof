import 'package:crowded/app.dart';
import 'package:crowded/data/app_store.dart';
import 'package:crowded/data/models.dart';
import 'package:crowded/data/reports_api.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:latlong2/latlong.dart';

import '../support/offline_fakes.dart';

final _now = DateTime(2026, 12, 3, 22);

const _recognition = 'a0000000-0000-4000-8000-000000000071';

/// Core's history of this participant: a report marked as helpful, a report
/// still pending and an answer about someone else's report.
class _History implements ReportsApi {
  String? failWith;
  int reads = 0;
  List<CoreContribution> items = [
    CoreContribution(
      type: 'REPORT',
      id: '80000000-0000-4000-8000-000000000001',
      reportId: '80000000-0000-4000-8000-000000000001',
      eventId: offlineEvent,
      eventName: 'Concerto na Avenida',
      categoryCode: 'ON_SITE_PROBLEM',
      description: 'Falta de água no bar principal',
      at: _now.subtract(const Duration(minutes: 40)),
      confirmedBy: 3,
      confirmed: true,
      incidentStatus: 'RESOLVED',
      recognition: CoreRecognition(
        id: _recognition,
        impact: 'INCIDENT_RESOLVED',
        grantedAt: _now.subtract(const Duration(minutes: 5)),
        reachedUsers: 1240,
        resolvedAfterMinutes: 18,
      ),
    ),
    CoreContribution(
      type: 'CONFIRMATION',
      id: 'a0000000-0000-4000-8000-000000000061',
      reportId: '80000000-0000-4000-8000-000000000009',
      eventId: offlineEvent,
      eventName: 'Concerto na Avenida',
      categoryCode: 'QUEUE_LENGTH',
      at: _now.subtract(const Duration(minutes: 20)),
      answer: 'YES',
      confirmedBy: 6,
      confirmed: true,
    ),
    CoreContribution(
      type: 'REPORT',
      id: '80000000-0000-4000-8000-000000000003',
      reportId: '80000000-0000-4000-8000-000000000003',
      eventId: offlineEvent,
      categoryCode: 'LOST_AND_FOUND',
      at: _now.subtract(const Duration(minutes: 10)),
      confirmedBy: 0,
      confirmed: false,
    ),
  ];

  @override
  Future<List<CoreContribution>> contributions() async {
    reads++;
    if (failWith != null) throw ReportsException(failWith!);
    return items;
  }

  @override
  Future<ConfirmationPrompt> confirmation(String reportId) =>
      throw UnimplementedError();

  @override
  Future<void> answer(String reportId, String answer, LatLng? location) =>
      throw UnimplementedError();

  @override
  Future<void> setLocationConsent(bool granted) => throw UnimplementedError();

  @override
  Future<ReportReceipt> submit(String eventId, ReportDraft draft) =>
      throw UnimplementedError();
}

void main() {
  late _History history;
  late AppStore store;

  setUp(() => history = _History());

  Future<void> open(
    WidgetTester tester,
    String location, {
    Size size = const Size(390, 1400),
  }) async {
    tester.view.physicalSize = size;
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    store = AppStore(
      clock: () => _now,
      notifications: QuietNotifications(),
      session: participant,
      connectionsApi: ListApi(),
      reportsApi: history,
    );
    await tester.pumpWidget(
      CrowdedApp(store: store, initialLocation: location),
    );
    await tester.pumpAndSettle();
  }

  testWidgets('P20 shows the history Core keeps, with what came of each', (
    tester,
  ) async {
    await open(tester, '/account/contributions');

    expect(history.reads, 1);
    expect(find.text('Falta de água no bar principal'), findsOneWidget);
    expect(
      find.text('A organização resolveu-o e enviou um alerta a 1 240 pessoas'),
      findsOneWidget,
    );
    expect(find.text('Respondeste Sim · confirmado'), findsOneWidget);
    expect(find.text('Perdidos e achados'), findsOneWidget);
    expect(find.text('Enviado à organização'), findsOneWidget);
    // The demo history is replaced by Core's.
    expect(find.text('Fila longa na Porta C'), findsNothing);
    expect(store.contributions.map((c) => c.kind), [
      ContributionKind.report,
      ContributionKind.confirmation,
      ContributionKind.helpful,
    ]);

    await tester.tap(find.text('Falta de água no bar principal'));
    await tester.pumpAndSettle();
    expect(find.text('O teu reporte ajudou!'), findsOneWidget);
    expect(find.text('Problema resolvido em 18 min'), findsOneWidget);
    expect(find.text('Alerta enviado a 1 240 pessoas'), findsOneWidget);
  });

  testWidgets('P20 keeps what it shows and offers to try again', (
    tester,
  ) async {
    history.failWith = 'NETWORK';
    await open(tester, '/account/contributions');

    expect(
      find.text('Não foi possível atualizar as contribuições'),
      findsOneWidget,
    );
    history.failWith = null;
    await tester.tap(find.text('Tentar novamente'));
    await tester.pumpAndSettle();
    expect(
      find.text('Não foi possível atualizar as contribuições'),
      findsNothing,
    );
    expect(find.text('Falta de água no bar principal'), findsOneWidget);
  });

  testWidgets('P15 opened from the notification reads the recognition', (
    tester,
  ) async {
    await open(
      tester,
      '/recognition/$_recognition',
      size: const Size(1440, 1000),
    );

    expect(find.text('O teu reporte ajudou!'), findsOneWidget);
    expect(
      find.text(
        'A organização do Concerto na Avenida marcou o teu reporte como útil.',
      ),
      findsOneWidget,
    );
    expect(find.text('18 min'), findsOneWidget);
    expect(find.text('1 240 pessoas'), findsOneWidget);
  });

  testWidgets('P15 shows only the impact the report had', (tester) async {
    history.items = [
      CoreContribution(
        type: 'REPORT',
        id: 'r-1',
        reportId: 'r-1',
        eventId: offlineEvent,
        eventName: 'Concerto na Avenida',
        categoryCode: 'ON_SITE_PROBLEM',
        at: _now.subtract(const Duration(minutes: 3)),
        confirmedBy: 0,
        confirmed: false,
        recognition: CoreRecognition(
          id: _recognition,
          impact: 'HELPFUL',
          grantedAt: _now,
        ),
      ),
    ];
    await open(tester, '/recognition/$_recognition');

    expect(find.text('O teu reporte ajudou!'), findsOneWidget);
    expect(find.text('IMPACTO'), findsNothing);
    expect(find.text('Problema no recinto'), findsWidgets);
  });

  testWidgets('P15 says so when the recognition is not this participant\'s', (
    tester,
  ) async {
    await open(tester, '/recognition/a0000000-0000-4000-8000-000000000099');

    expect(find.text('Não encontrámos este reconhecimento'), findsOneWidget);
  });
}
