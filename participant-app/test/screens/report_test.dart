import 'dart:convert';
import 'dart:typed_data';

import 'package:crowded/app.dart';
import 'package:crowded/data/app_store.dart';
import 'package:crowded/data/device_location.dart';
import 'package:crowded/data/events_api.dart';
import 'package:crowded/data/models.dart';
import 'package:crowded/data/report_photo.dart';
import 'package:crowded/data/reports_api.dart';
import 'package:crowded/ui/ui.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:latlong2/latlong.dart';

import '../support/offline_fakes.dart';

/// The day of Core's ticketed event, before it starts.
final _now = DateTime(2026, 12, 3, 19);

const _venue = LatLng(41.1466, -8.6057);

/// A one-pixel PNG, so the form can show it.
final _png = base64Decode(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGP4z8DwHwAF'
  'AAH/iZk9HQAAAABJRU5ErkJggg==',
);

/// Core's page, with where the venue is and its queue points.
class _Pages extends PagesApi {
  @override
  Future<EventPage> page(String eventId) async => eventPageFromJson({
    'id': eventId,
    'name': 'Concerto no Coliseu',
    'status': 'SCHEDULED',
    'startDateTime': '2026-12-03T20:00:00Z',
    'venue': {
      'name': 'Coliseu do Porto',
      'district': 'Porto',
      'latitude': _venue.latitude,
      'longitude': _venue.longitude,
    },
    'organization': {'id': 'o-1', 'name': 'Coliseu'},
    'queuePoints': ['Porta A', 'Bar principal'],
    'venueRadiusMeters': 500,
  })!;
}

/// Ana's queue report at Porta A, which this participant was asked about.
const _askedReport = '80000000-0000-4000-8000-000000000002';

class _Reports implements ReportsApi {
  final sent = <ReportDraft>[];
  String? failWith;
  bool confirmationRequested = false;
  final consents = <bool>[];
  final answers = <(String, String, LatLng?)>[];
  String? answerFailsWith;

  @override
  Future<ConfirmationPrompt> confirmation(String reportId) async {
    if (reportId != _askedReport) throw const ReportsException('HTTP_404');
    return ConfirmationPrompt(
      reportId: reportId,
      eventId: offlineEvent,
      eventName: 'Concerto no Coliseu',
      categoryCode: 'QUEUE_LENGTH',
      queuePoint: 'Porta A',
      waitMinutes: 30,
      reportedAt: _now.subtract(const Duration(minutes: 3)),
    );
  }

  @override
  Future<void> answer(String reportId, String answer, LatLng? location) async {
    if (answerFailsWith != null) throw ReportsException(answerFailsWith!);
    answers.add((reportId, answer, location));
  }

  @override
  Future<void> setLocationConsent(bool granted) async => consents.add(granted);

  @override
  Future<List<CoreContribution>> contributions() => throw UnimplementedError();

  @override
  Future<ReportReceipt> submit(String eventId, ReportDraft draft) async {
    if (failWith != null) throw ReportsException(failWith!);
    sent.add(draft);
    return ReportReceipt(
      id: 'r-${sent.length}',
      confirmationRequested: confirmationRequested,
    );
  }
}

class _Locator implements DeviceLocation {
  LatLng? position = _venue;
  int reads = 0;

  @override
  Future<LatLng?> approximate() async {
    reads++;
    return position;
  }
}

class _Photos implements PhotoPicker {
  ReportPhoto? photo = ReportPhoto(_png, 'porta.png');
  final asked = <PhotoSource>[];

  @override
  Future<ReportPhoto?> pick(PhotoSource source) async {
    asked.add(source);
    return photo;
  }
}

const _mobile = Size(390, 1600);
const _desktop = Size(1440, 1200);

void main() {
  late _Reports reports;
  late _Locator locator;
  late _Photos photos;
  late AppStore store;

  setUp(() {
    reports = _Reports();
    locator = _Locator();
    photos = _Photos();
  });

  Future<void> openReport(WidgetTester tester, {Size size = _mobile}) async {
    tester.view.physicalSize = size;
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    store = AppStore(
      clock: () => _now,
      notifications: QuietNotifications(),
      events: _Pages(),
      session: participant,
      connectionsApi: ListApi(),
      reportsApi: reports,
      deviceLocation: locator,
      photoPicker: photos,
    );
    await store.refreshConnections();
    await tester.pumpWidget(
      CrowdedApp(store: store, initialLocation: '/event/$offlineEvent'),
    );
    await tester.pumpAndSettle();
    final floating = find.byType(AppReportButton);
    await tester.tap(
      floating.evaluate().isEmpty ? find.text('Reportar') : floating,
    );
    await tester.pumpAndSettle();
    await tester.tap(find.text('Permitir localização'));
    await tester.pumpAndSettle();
  }

  Future<void> tap(WidgetTester tester, Finder finder) async {
    await tester.ensureVisible(finder);
    await tester.pumpAndSettle();
    await tester.tap(finder);
    await tester.pumpAndSettle();
  }

  final send = find.widgetWithText(AppButton, 'Enviar reporte');
  final addPhoto = find.text('Tirar foto ou escolher da galeria');

  testWidgets('sends a crowd report with a photo and the position', (
    tester,
  ) async {
    await openReport(tester);

    await tap(tester, find.text('Lotação'));
    expect(find.text('Onde?'), findsNothing);
    expect(tester.widget<AppButton>(send).onPressed, isNull);
    await tap(tester, find.text('Elevada'));
    await tap(tester, addPhoto);
    await tap(tester, find.text('Tirar foto'));
    expect(find.text('Remover foto'), findsOneWidget);
    await tap(tester, send);

    final draft = reports.sent.single;
    expect(draft.categoryCode, 'CROWD_LEVEL');
    expect(draft.crowdLevel, 'HIGH');
    expect(draft.queuePoint, isNull);
    expect(draft.location!.latitude, _venue.latitude);
    expect(draft.photo!.name, 'porta.png');
    expect(photos.asked, [PhotoSource.camera]);
    expect(find.text('Reporte enviado'), findsOneWidget);
    expect(find.textContaining('A pedir confirmação'), findsNothing);
    expect(store.lastReport!.title, 'Lotação');
  });

  testWidgets('reads the position once for each report', (tester) async {
    await openReport(tester);
    await tap(tester, find.text('Acessibilidade'));
    await tap(tester, send);

    expect(locator.reads, 1);
    expect(reports.sent.single.location, _venue);

    // The position is not kept: the next report reads it again.
    await tap(tester, find.text('Voltar ao evento'));
    await tester.tap(find.byType(AppReportButton));
    await tester.pumpAndSettle();
    await tap(tester, find.text('Acessibilidade'));
    await tap(tester, send);

    expect(locator.reads, 2);
  });

  testWidgets("reports a queue at one of the event's points", (tester) async {
    reports.confirmationRequested = true;
    await openReport(tester);

    await tap(tester, find.text('Fila'));
    await tap(tester, find.text('Escolher'));
    await tap(tester, find.text('Bar principal').last);
    await tap(tester, find.text('10–20'));
    await tap(tester, send);

    expect(reports.sent.single.queuePoint, 'Bar principal');
    expect(reports.sent.single.waitMinutes, 15);
    expect(store.lastReport!.title, 'Fila no Bar principal');
    // Core asked participants nearby to confirm it.
    expect(find.textContaining('A pedir confirmação'), findsOneWidget);
    expect(
      store.contributions.first.status,
      'Enviado · a pedir confirmação a quem está perto',
    );
    // Allowing the location in P10 is kept in Core.
    expect(reports.consents, [true]);
  });

  Future<void> openConfirmation(WidgetTester tester, String reportId) async {
    tester.view.physicalSize = _mobile;
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    store = AppStore(
      clock: () => _now,
      notifications: QuietNotifications(),
      events: _Pages(),
      session: participant,
      connectionsApi: ListApi(),
      reportsApi: reports,
      deviceLocation: locator,
    );
    await store.refreshConnections();
    await tester.pumpWidget(
      CrowdedApp(
        store: store,
        initialLocation: '/event/$offlineEvent?confirm=$reportId',
      ),
    );
    await tester.pumpAndSettle();
  }

  testWidgets("answers Core's request to confirm a report from the venue", (
    tester,
  ) async {
    await openConfirmation(tester, _askedReport);
    await tap(tester, find.text('Permitir localização'));

    expect(find.text('Confirmas isto?'), findsOneWidget);
    expect(find.text('Fila · Porta A'), findsOneWidget);
    expect(find.text('Espera de 20 a 40 minutos'), findsOneWidget);
    await tap(tester, find.text('Sim'));

    expect(reports.answers.single, (_askedReport, 'YES', _venue));
    expect(locator.reads, 1);
    expect(
      store.confirmationRequest(_askedReport)!.answer,
      ConfirmationAnswer.yes,
    );
    expect(store.contributions.first.status, 'Respondeste Sim');
  });

  testWidgets("does not send 'Não consigo ver daqui'", (tester) async {
    await openConfirmation(tester, _askedReport);
    await tap(tester, find.text('Permitir localização'));
    await tap(tester, find.text('Não consigo ver daqui'));

    expect(reports.answers, isEmpty);
    expect(
      find.text('Obrigado. Esta resposta não conta para a estimativa.'),
      findsOneWidget,
    );
  });

  testWidgets("says why Core refused the answer and keeps it open", (
    tester,
  ) async {
    reports.answerFailsWith = 'ALREADY_ANSWERED';
    await openConfirmation(tester, _askedReport);
    await tap(tester, find.text('Permitir localização'));
    await tap(tester, find.text('Não'));

    expect(find.text('Já respondeste a este pedido.'), findsOneWidget);
    expect(store.confirmationRequest(_askedReport)!.answer, isNull);
    expect(
      store.contributions.where((c) => c.id == 'confirmation-$_askedReport'),
      isEmpty,
    );
  });

  testWidgets('asks nothing about a report it was not asked to confirm', (
    tester,
  ) async {
    await openConfirmation(tester, '80000000-0000-4000-8000-000000000009');

    expect(find.text('Permitir localização'), findsNothing);
    expect(find.text('Confirmas isto?'), findsNothing);
  });

  testWidgets('can remove the photo before sending', (tester) async {
    await openReport(tester);
    await tap(tester, find.text('Acessibilidade'));
    await tap(tester, addPhoto);
    await tap(tester, find.text('Escolher da galeria'));
    await tap(tester, find.text('Remover foto'));
    await tap(tester, send);

    expect(reports.sent.single.photo, isNull);
    expect(photos.asked, [PhotoSource.gallery]);
  });

  testWidgets('refuses a photo that is not an image', (tester) async {
    photos.photo = ReportPhoto(Uint8List.fromList([1, 2, 3]), 'a.txt');
    await openReport(tester);
    await tap(tester, find.text('Acessibilidade'));
    await tap(tester, addPhoto);
    await tap(tester, find.text('Tirar foto'));

    expect(find.text('Usa uma foto JPEG, PNG ou WebP.'), findsOneWidget);
    expect(find.text('Remover foto'), findsNothing);
  });

  for (final MapEntry(key: code, value: message) in const {
    'RATE_LIMITED': 'Já enviaste muitos reportes. Tenta mais tarde.',
    'EVENT_CLOSED': 'Este evento já não aceita reportes.',
    'NETWORK': 'Sem ligação. Tenta de novo.',
    'HTTP_500': 'Não foi possível enviar o reporte. Tenta de novo.',
  }.entries) {
    testWidgets('keeps the form and explains $code', (tester) async {
      reports.failWith = code;
      await openReport(tester);
      await tap(tester, find.text('Acessibilidade'));
      await tap(tester, send);

      expect(find.text(message), findsOneWidget);
      expect(tester.widget<AppButton>(send).onPressed, isNotNull);
      expect(store.lastReport, isNull);
    });
  }

  testWidgets('away from the venue only lost items can be reported', (
    tester,
  ) async {
    locator.position = const LatLng(41.2, -8.6057);
    await openReport(tester);

    expect(find.text('Não estás perto do recinto'), findsOneWidget);
    await tap(tester, find.text('Perdeste alguma coisa?'));
    await tester.enterText(find.byType(TextFormField), 'Um casaco azul');
    await tester.pumpAndSettle();
    await tap(tester, send);

    expect(reports.sent.single.categoryCode, 'LOST_AND_FOUND');
    expect(reports.sent.single.location, isNull);
  });

  testWidgets('says when the position cannot be read', (tester) async {
    locator.position = null;
    await openReport(tester);

    expect(find.text('Não sabemos onde estás'), findsOneWidget);
    await tap(tester, find.text('Tentar novamente'));
    expect(find.text('Continuamos sem a tua localização.'), findsOneWidget);
  });

  for (final MapEntry(key: name, value: size) in const {
    'mobile': _mobile,
    'desktop': _desktop,
  }.entries) {
    testWidgets('the form is accessible on $name', (tester) async {
      await openReport(tester, size: size);
      await tap(tester, find.text('Fila'));

      expect(find.text('Onde?'), findsOneWidget);
      expect(addPhoto, findsOneWidget);
      await expectLater(tester, meetsGuideline(labeledTapTargetGuideline));
      await expectLater(tester, meetsGuideline(textContrastGuideline));
    });
  }
}
