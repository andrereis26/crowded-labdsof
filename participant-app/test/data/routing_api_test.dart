import 'dart:async';
import 'dart:convert';

import 'package:crowded/data/routing_api.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:latlong2/latlong.dart';

const _from = LatLng(41.1407, -8.6130);
const _to = LatLng(41.1480, -8.6250);

final _route = {
  'code': 'Ok',
  'routes': [
    {
      'distance': 1772.4,
      'duration': 1418.2,
      'geometry': {
        'coordinates': [
          [-8.6129, 41.1407],
          [-8.6200, 41.1450],
          [-8.6250, 41.1480],
        ],
      },
    },
  ],
};

HttpRoutingApi _api(
  MockClientHandler handler, {
  Duration timeout = const Duration(seconds: 1),
  Duration minInterval = Duration.zero,
}) => HttpRoutingApi(
  client: MockClient(handler),
  timeout: timeout,
  minInterval: minInterval,
);

void main() {
  test('asks the server of the travel mode and reads the route', () async {
    final urls = <Uri>[];
    final api = _api((request) async {
      urls.add(request.url);
      return http.Response(jsonEncode(_route), 200);
    });

    final walk = await api.route(_from, _to, TravelMode.walk);
    await api.route(_from, _to, TravelMode.car);

    expect(urls[0].path, startsWith('/routed-foot/route/v1/driving/'));
    expect(urls[1].path, startsWith('/routed-car/route/v1/driving/'));
    // Longitude first, as the provider reads it.
    expect(urls[0].path, endsWith('-8.613,41.1407;-8.625,41.148'));
    expect(walk.distanceMeters, 1772.4);
    expect(walk.duration, const Duration(seconds: 1418));
    expect(walk.path.first, const LatLng(41.1407, -8.6129));
    expect(walk.path.last, _to);
  });

  test('waits between two requests, as the provider asks', () async {
    final sent = <DateTime>[];
    final api = _api((request) async {
      sent.add(DateTime.now());
      return http.Response(jsonEncode(_route), 200);
    }, minInterval: const Duration(milliseconds: 300));

    await api.route(_from, _to, TravelMode.walk);
    await api.route(_from, _to, TravelMode.car);

    expect(
      sent[1].difference(sent[0]),
      greaterThanOrEqualTo(const Duration(milliseconds: 290)),
    );
  });

  test('fails as unavailable on an error or a timeout', () async {
    expect(
      _api((_) async => http.Response('', 429))
          .route(_from, _to, TravelMode.walk),
      throwsA(
        isA<RoutingException>().having((e) => e.code, 'code', 'UNAVAILABLE'),
      ),
    );
    final slow = _api(
      (_) => Completer<http.Response>().future,
      timeout: const Duration(milliseconds: 20),
    );
    expect(
      slow.route(_from, _to, TravelMode.car),
      throwsA(
        isA<RoutingException>().having((e) => e.code, 'code', 'UNAVAILABLE'),
      ),
    );
  });

  test('fails as invalid on a route that cannot be read', () async {
    for (final body in [
      '<html>',
      '{"code":"NoRoute","routes":[]}',
      '{"code":"Ok","routes":[{"distance":"x"}]}',
      '{"code":"Ok","routes":[{"distance":1,"duration":1,'
          '"geometry":{"coordinates":[[1,2]]}}]}',
    ]) {
      expect(
        _api((_) async => http.Response(body, 200))
            .route(_from, _to, TravelMode.walk),
        throwsA(
          isA<RoutingException>().having((e) => e.code, 'code', 'INVALID'),
        ),
      );
    }
  });
}
