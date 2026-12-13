import 'dart:async';
import 'dart:convert';

import 'package:crowded/data/transport_api.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:latlong2/latlong.dart';

final _now = DateTime.utc(2026, 12, 3, 18);
int _unix(DateTime t) => t.millisecondsSinceEpoch ~/ 1000;

const _venue = LatLng(38.7075, -9.1364);

Map<String, dynamic> _stop(
  String id,
  double lat,
  double lon, {
  List<String> lines = const ['3708'],
}) => {
  'id': id,
  'lat': lat,
  'lon': lon,
  'long_name': 'Paragem $id',
  'line_ids': lines,
};

Map<String, dynamic> _arrival(
  String line,
  String headsign,
  DateTime at, {
  DateTime? estimated,
}) => {
  'line_id': '[YA15B]$line',
  'headsign': headsign,
  'scheduled_arrival_unix': _unix(at),
  'estimated_arrival_unix': estimated == null ? null : _unix(estimated),
};

Map<String, dynamic> _alert(
  String title,
  List<Map<String, String>> entities, {
  int? start,
  int? end,
}) => {
  'header_text': {
    'translation': [
      {'language': 'pt', 'text': title},
    ],
  },
  'informed_entity': entities,
  'active_period': [
    {'start': start ?? _unix(_now) - 3600, 'end': end ?? _unix(_now) + 3600},
  ],
};

/// The operator's API: [answers] by path, or a failure.
HttpTransportApi _api(
  Map<String, Object?> answers, {
  Duration timeout = const Duration(seconds: 1),
  List<String>? asked,
}) => HttpTransportApi(
  client: MockClient((request) async {
    asked?.add(request.url.path);
    final answer = answers[request.url.path.replaceFirst('/v2', '')];
    if (answer is http.Response) return answer;
    if (answer is Future<http.Response>) return answer;
    if (answer == null) return http.Response('', 404);
    return http.Response(
      jsonEncode(answer),
      200,
      headers: {'content-type': 'application/json; charset=utf-8'},
    );
  }),
  clock: () => _now,
  timeout: timeout,
  stopsTimeout: timeout,
);

void main() {
  final stops = [
    _stop('near', 38.7076, -9.1365),
    _stop('far', 38.7300, -9.1000),
    _stop('empty', 38.7075, -9.1364, lines: const []),
  ];

  test('lists the next arrivals at the stops near the venue', () async {
    final asked = <String>[];
    final api = _api({
      '/stops': stops,
      '/arrivals/by_stop/near': [
        _arrival(
          '3708',
          'Costa da Caparica',
          _now.subtract(const Duration(minutes: 3)),
        ),
        _arrival(
          '3708',
          'Costa da Caparica',
          _now.add(const Duration(minutes: 20)),
        ),
        _arrival(
          '3708',
          'Costa da Caparica',
          _now.add(const Duration(minutes: 5)),
        ),
        _arrival(
          '3708',
          'Costa da Caparica',
          _now.add(const Duration(minutes: 35)),
        ),
        _arrival(
          '1604',
          'Carcavelos',
          _now.add(const Duration(minutes: 7)),
          estimated: _now.add(const Duration(minutes: 9)),
        ),
      ],
      '/alerts': <Object>[],
    }, asked: asked);

    final found = await api.near(_venue);

    expect(found.operator, 'Carris Metropolitana');
    expect(found.updatedAt, _now);
    expect(found.lines.map((l) => l.line), ['3708', '1604']);
    final first = found.lines.first;
    expect(first.headsign, 'Costa da Caparica');
    expect(first.stopName, 'Paragem near');
    // Past arrivals are left out; two remain, soonest first.
    expect(first.next.map((t) => t.toUtc()), [
      _now.add(const Duration(minutes: 5)),
      _now.add(const Duration(minutes: 20)),
    ]);
    // The estimate of a vehicle on its way replaces the timetable.
    expect(found.lines.last.next.map((t) => t.toUtc()), [
      _now.add(const Duration(minutes: 9)),
    ]);
    // Only the stop in range with a line was asked for.
    expect(asked, ['/v2/stops', '/v2/alerts', '/v2/arrivals/by_stop/near']);
  });

  test('says no stop is near when the venue is outside its area', () async {
    final found = await _api({'/stops': stops})
        .near(const LatLng(41.14, -8.61));

    expect(found.isEmpty, isTrue);
  });

  test('reports the alerts for a line and for a stop', () async {
    final found = await _api({
      '/stops': stops,
      '/arrivals/by_stop/near': [
        _arrival('1528', 'Queluz', _now.add(const Duration(minutes: 4))),
        _arrival('3708', 'Costa', _now.add(const Duration(minutes: 6))),
      ],
      '/alerts': [
        _alert('1528 | Alteração de Horário', [
          {'agency_id': 'LA77N', 'route_id': '[LA77N]1528_0'},
        ]),
        _alert('Paragem sem serviço', [
          {'stop_id': 'near'},
        ]),
        // Over, and about a stop that is not near: not reported.
        _alert('Já acabou', [
          {'route_id': '[LA77N]3708_0'},
        ], end: _unix(_now) - 60),
        _alert('Outra paragem', [
          {'stop_id': 'far'},
        ]),
      ],
    }).near(_venue);

    final line = found.lines.firstWhere((l) => l.line == '1528');
    expect(line.disruption, '1528 | Alteração de Horário');
    expect(found.lines.firstWhere((l) => l.line == '3708').disruption, isNull);
    expect(found.generalDisruptions, ['Paragem sem serviço']);
  });

  test(
    'turns back an alert text that arrives with its accents spoiled',
    () async {
      final found = await _api({
        '/stops': stops,
        '/arrivals/by_stop/near': [
          _arrival('1528', 'Queluz', _now.add(const Duration(minutes: 4))),
        ],
        '/alerts': [
          _alert(latin1.decode(utf8.encode('1528 | Alteração de Horário')), [
            {'agency_id': 'LA77N', 'route_id': '[LA77N]1528_0'},
          ]),
        ],
      }).near(_venue);

      expect(found.lines.single.disruption, '1528 | Alteração de Horário');
    },
  );

  test('reads the list of every stop once and keeps it', () async {
    final asked = <String>[];
    final api = _api({
      '/stops': stops,
      '/arrivals/by_stop/near': [
        _arrival('3708', 'Costa', _now.add(const Duration(minutes: 6))),
      ],
      '/alerts': <Object>[],
    }, asked: asked);

    await api.near(_venue);
    await api.near(_venue);

    expect(asked.where((path) => path == '/v2/stops'), hasLength(1));
    expect(
      asked.where((path) => path == '/v2/arrivals/by_stop/near'),
      hasLength(2),
    );
  });

  test('keeps the arrivals when the alerts cannot be read', () async {
    final found = await _api({
      '/stops': stops,
      '/arrivals/by_stop/near': [
        _arrival('3708', 'Costa', _now.add(const Duration(minutes: 6))),
      ],
      '/alerts': http.Response('boom', 500),
    }).near(_venue);

    expect(found.lines.single.disruption, isNull);
  });

  test('rejects invalid records and keeps the valid ones', () async {
    final found = await _api({
      '/stops': [
        'not a stop',
        {'id': 7, 'lat': 'x'},
        ...stops,
      ],
      '/arrivals/by_stop/near': [
        {'line_id': 3708},
        'nonsense',
        _arrival('3708', 'Costa', _now.add(const Duration(minutes: 6))),
      ],
      '/alerts': [
        {'informed_entity': 'x'},
      ],
    }).near(_venue);

    expect(found.lines.single.line, '3708');
  });

  test('fails as unavailable when the operator does not answer', () async {
    expect(
      _api({'/stops': http.Response('', 503)}).near(_venue),
      throwsA(
        isA<TransportException>().having((e) => e.code, 'code', 'UNAVAILABLE'),
      ),
    );
    expect(
      _api({'/stops': http.Response('', 404)}).near(_venue),
      throwsA(isA<TransportException>()),
    );
  });

  test('fails as unavailable when the operator is too slow', () async {
    final api = _api({
      '/stops': Completer<http.Response>().future,
    }, timeout: const Duration(milliseconds: 20));

    expect(
      api.near(_venue),
      throwsA(
        isA<TransportException>().having((e) => e.code, 'code', 'UNAVAILABLE'),
      ),
    );
  });

  test('fails as invalid when the operator sends something else', () async {
    for (final body in ['<html>', '{"stops": []}']) {
      expect(
        _api({'/stops': http.Response(body, 200)}).near(_venue),
        throwsA(
          isA<TransportException>().having((e) => e.code, 'code', 'INVALID'),
        ),
      );
    }
  });

  test('fails when the arrivals of a stop cannot be had', () async {
    expect(
      _api({'/stops': stops, '/arrivals/by_stop/near': http.Response('', 500)})
          .near(_venue),
      throwsA(isA<TransportException>()),
    );
  });
}
