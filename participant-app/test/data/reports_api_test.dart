import 'dart:convert';
import 'dart:typed_data';

import 'package:crowded/data/report_photo.dart';
import 'package:crowded/data/reports_api.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:latlong2/latlong.dart';

final _jpeg = Uint8List.fromList([0xFF, 0xD8, 0xFF, 0xE0, 1, 2, 3]);

HttpReportsApi _api(MockClientHandler handler) => HttpReportsApi(
  client: MockClient(handler),
  baseUrl: 'http://core.test/api',
);

Future<String> _code(HttpReportsApi api) async {
  try {
    await api.submit('e-1', const ReportDraft(categoryCode: 'CROWD_LEVEL'));
  } on ReportsException catch (e) {
    return e.code;
  }
  return 'accepted';
}

void main() {
  test('sends the report and its photo as one multipart request', () async {
    late http.Request sent;
    final api = _api((request) async {
      sent = request;
      return http.Response(
        '{"reportId":"r-1","confirmationRequested":true}',
        201,
      );
    });

    final receipt = await api.submit(
      'e-1',
      ReportDraft(
        categoryCode: 'QUEUE_LENGTH',
        queuePoint: 'Porta C',
        waitMinutes: 30,
        location: const LatLng(41.14, -8.61),
        photo: ReportPhoto(_jpeg, 'fila.jpg'),
      ),
    );

    expect(receipt.id, 'r-1');
    expect(receipt.confirmationRequested, isTrue);
    expect(sent.url.path, '/api/events/e-1/reports');
    expect(sent.headers['content-type'], startsWith('multipart/form-data'));
    final body = latin1.decode(sent.bodyBytes);
    expect(body, contains('name="report"'));
    expect(body, contains('content-type: application/json'));
    expect(body, contains('"reportedQueuePoint":"Porta C"'));
    expect(body, contains('"reportedWaitMinutes":30'));
    expect(body, contains('"latitude":41.14'));
    expect(body, contains('name="photo"; filename="fila.jpg"'));
    expect(body, isNot(contains('"description"')));
  });

  test('sends again once after an expired session', () async {
    var calls = 0;
    final api = _api((request) async {
      calls++;
      return calls == 1
          ? http.Response('', 401)
          : http.Response('{"reportId":"r-1"}', 201);
    });

    final receipt = await api.submit(
      'e-1',
      const ReportDraft(categoryCode: 'CROWD_LEVEL'),
    );

    expect(calls, 2);
    expect(receipt.confirmationRequested, isFalse);
  });

  test("keeps Core's error code", () async {
    expect(
      await _code(
        _api((_) async => http.Response('{"code":"RATE_LIMITED"}', 429)),
      ),
      'RATE_LIMITED',
    );
    expect(
      await _code(_api((_) async => http.Response('oops', 500))),
      'HTTP_500',
    );
    expect(
      await _code(_api((_) => throw http.ClientException('down'))),
      'NETWORK',
    );
  });

  test('takes JPEG, PNG and WebP photos up to 5 MB', () {
    ReportPhoto photo(List<int> bytes) =>
        ReportPhoto(Uint8List.fromList(bytes), 'foto');

    expect(photo(_jpeg).refusal, isNull);
    expect(photo([0x89, 0x50, 0x4E, 0x47, 0]).mediaType, 'image/png');
    expect(
      photo([...'RIFF'.codeUnits, 0, 0, 0, 0, ...'WEBP'.codeUnits]).mediaType,
      'image/webp',
    );
    expect(photo('GIF89a'.codeUnits).refusal, contains('JPEG'));
    final large = Uint8List(maxPhotoBytes + 1)..setAll(0, _jpeg);
    expect(ReportPhoto(large, 'foto').refusal, contains('5 MB'));
  });

  test('reads the report this participant was asked to confirm', () async {
    late http.Request sent;
    final api = _api((request) async {
      sent = request;
      return http.Response(
        jsonEncode({
          'reportId': 'r-1',
          'eventId': 'e-1',
          'eventName': 'Festival',
          'categoryCode': 'CROWD_LEVEL',
          'reportedCrowdLevel': 'HIGH',
          'reportedQueuePoint': null,
          'reportedWaitMinutes': null,
          'reportedAt': '2026-12-20T21:00:00Z',
          'answer': 'NO',
        }),
        200,
      );
    });

    final prompt = await api.confirmation('r-1');

    expect(sent.method, 'GET');
    expect(
      sent.url.toString(),
      'http://core.test/api/reports/r-1/confirmation',
    );
    expect(prompt.crowdLevel, 'HIGH');
    expect(prompt.answer, 'NO');
    expect(prompt.reportedAt.toUtc(), DateTime.utc(2026, 12, 20, 21));
  });

  test('answers with the position and grants the location consent', () async {
    final sent = <http.Request>[];
    final api = _api((request) async {
      sent.add(request);
      return request.url.path.endsWith('confirmation')
          ? http.Response('', 204)
          : http.Response('{"granted":true}', 200);
    });

    await api.answer('r-1', 'YES', const LatLng(41.17, -8.68));
    await api.setLocationConsent(true);

    expect(sent[0].method, 'PUT');
    expect(jsonDecode(sent[0].body), {
      'answer': 'YES',
      'location': {'latitude': 41.17, 'longitude': -8.68},
    });
    expect(sent[1].url.path, '/api/me/location-consent');
    expect(jsonDecode(sent[1].body), {'granted': true});
  });

  test("gives Core's refusal of an answer, or NETWORK", () async {
    Future<String> refusal(MockClientHandler handler) async {
      try {
        await _api(handler).answer('r-1', 'NO', null);
      } on ReportsException catch (e) {
        return e.code;
      }
      return 'accepted';
    }

    expect(
      await refusal((_) async => http.Response('{"code":"NOT_AT_VENUE"}', 400)),
      'NOT_AT_VENUE',
    );
    expect(await refusal((_) async => http.Response('', 502)), 'HTTP_502');
    expect(
      await refusal((_) async => throw http.ClientException('offline')),
      'NETWORK',
    );
  });

  test('reads the participant\'s own contributions and recognitions', () async {
    late http.Request sent;
    final api = _api((request) async {
      sent = request;
      return http.Response.bytes(
        utf8.encode(
          jsonEncode([
            {
              'type': 'REPORT',
              'id': 'r-1',
              'reportId': 'r-1',
              'eventId': 'e-1',
              'eventName': 'Festival Margens',
              'categoryCode': 'ON_SITE_PROBLEM',
              'description': 'Falta de água',
              'at': '2026-12-12T20:00:00Z',
              'answer': null,
              'confirmedBy': 6,
              'confirmed': true,
              'incidentStatus': 'RESOLVED',
              'recognition': {
                'id': 'g-1',
                'impact': 'INCIDENT_RESOLVED',
                'reachedUsers': 1240,
                'grantedAt': '2026-12-12T20:30:00Z',
                'resolvedAfterMinutes': 18,
              },
            },
            {
              'type': 'CONFIRMATION',
              'id': 'c-1',
              'reportId': 'r-9',
              'eventId': 'e-1',
              'eventName': 'Festival Margens',
              'categoryCode': 'QUEUE_LENGTH',
              'description': null,
              'at': '2026-12-12T19:00:00Z',
              'answer': 'YES',
              'confirmedBy': 2,
              'confirmed': false,
              'incidentStatus': null,
              'recognition': null,
            },
          ]),
        ),
        200,
      );
    });

    final [report, answer] = await api.contributions();

    expect(sent.method, 'GET');
    expect(sent.url.path, '/api/me/contributions');
    expect(report.type, 'REPORT');
    expect(report.description, 'Falta de água');
    expect(report.confirmedBy, 6);
    expect(report.confirmed, isTrue);
    expect(report.incidentStatus, 'RESOLVED');
    expect(report.recognition!.id, 'g-1');
    expect(report.recognition!.impact, 'INCIDENT_RESOLVED');
    expect(report.recognition!.reachedUsers, 1240);
    expect(report.recognition!.resolvedAfterMinutes, 18);
    expect(report.at, DateTime.utc(2026, 12, 12, 20).toLocal());
    expect(answer.answer, 'YES');
    expect(answer.recognition, isNull);
    expect(answer.description, isNull);
  });

  test('explains why the contributions could not be read', () async {
    Future<String> code(MockClientHandler handler) async {
      try {
        await _api(handler).contributions();
      } on ReportsException catch (e) {
        return e.code;
      }
      return 'read';
    }

    expect(
      await code(
        (_) async => http.Response('{"code":"NOT_AUTHENTICATED"}', 401),
      ),
      'NOT_AUTHENTICATED',
    );
    expect(await code((_) async => http.Response('oops', 502)), 'HTTP_502');
    expect(await code((_) async => http.Response('{}', 200)), 'HTTP_200');
    expect(await code((_) => throw http.ClientException('offline')), 'NETWORK');
  });
}
