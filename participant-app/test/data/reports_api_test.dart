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
}
