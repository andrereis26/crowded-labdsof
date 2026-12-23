import 'dart:async';

import 'package:crowded/data/device_location.dart';
import 'package:crowded/data/events_api.dart';
import 'package:crowded/data/models.dart' show Survey;
import 'package:crowded/data/routing_api.dart';
import 'package:crowded/data/transport_api.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/painting.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:latlong2/latlong.dart';

export 'package:crowded/data/device_location.dart';

const venueEvent = '30000000-0000-4000-8000-000000000009';

/// Where the fake venue is: the Lisbon area, which the operator covers.
const venuePoint = LatLng(38.7075, -9.1364);

/// Core's page of an event with its address and coordinates.
class VenuePages implements EventsApi {
  @override
  Future<List<Survey>> surveys(String eventId) async => const [];

  @override
  Future<String> answerSurvey(String surveyId, String answer) async => answer;

  VenuePages({this.withLocation = true});

  final bool withLocation;

  @override
  Future<EventPage> page(String eventId) async => eventPageFromJson({
    'id': eventId,
    'name': 'Festival Margens',
    'status': 'SCHEDULED',
    'startDateTime': '2026-12-03T20:00:00Z',
    'doorsOpenAt': '2026-12-03T19:00:00Z',
    'venue': {
      'name': 'Praça do Comércio',
      'address': 'Praça do Comércio, 1100-148 Lisboa',
      'district': 'Lisboa',
      if (withLocation) 'latitude': venuePoint.latitude,
      if (withLocation) 'longitude': venuePoint.longitude,
    },
    'organization': {'id': 'o-1', 'name': 'Margens'},
  })!;

  @override
  Future<List<CoreChange>> changes(String eventId) async => [];

  @override
  Stream<EventPage> live(String eventId) =>
      StreamController<EventPage>().stream;

  @override
  Future<Uint8List> image(String eventId) async =>
      throw const EventsException('EVENT_IMAGE_NOT_FOUND');
}

/// The operator's arrivals, which a test can make fail or hold back.
class FakeTransport implements TransportApi {
  FakeTransport(this.answer);

  NearbyTransport answer;
  String? failWith;
  int calls = 0;

  @override
  Future<NearbyTransport> near(LatLng venue) async {
    calls++;
    final code = failWith;
    if (code != null) throw TransportException(code);
    return answer;
  }
}

/// The routing provider, which a test can make fail.
class FakeRouting implements RoutingApi {
  String? failWith;

  /// The modes that fail, when only some do.
  final failing = <TravelMode>{};
  final asked = <(LatLng, LatLng, TravelMode)>[];

  @override
  Future<RouteEstimate> route(LatLng from, LatLng to, TravelMode mode) async {
    asked.add((from, to, mode));
    final code = failWith ?? (failing.contains(mode) ? 'UNAVAILABLE' : null);
    if (code != null) throw RoutingException(code);
    return switch (mode) {
      TravelMode.walk => RouteEstimate(
        distanceMeters: 1772,
        duration: const Duration(seconds: 1418),
        path: [from, to],
      ),
      TravelMode.car => RouteEstimate(
        distanceMeters: 2300,
        duration: const Duration(seconds: 281),
        path: [from, to],
      ),
    };
  }
}

/// The device's position, which a test can refuse.
class FakeLocation implements DeviceLocation {
  FakeLocation([this.position = const LatLng(38.7223, -9.1393)]);

  LatLng? position;
  int calls = 0;

  @override
  Future<LatLng?> approximate() async {
    calls++;
    return position;
  }
}

/// Tiles that never arrive, so a test needs no network.
class PendingTiles extends TileProvider {
  @override
  ImageProvider getImage(TileCoordinates coordinates, TileLayer options) =>
      _Tile(Completer<ImageInfo>().future);
}

/// Tiles that all fail, as when the maps provider is down.
class FailingTiles extends TileProvider {
  @override
  ImageProvider getImage(TileCoordinates coordinates, TileLayer options) =>
      _Tile(Future<ImageInfo>.error(Exception('tile')));
}

class _Tile extends ImageProvider<_Tile> {
  _Tile(this._info);

  final Future<ImageInfo> _info;

  @override
  Future<_Tile> obtainKey(ImageConfiguration configuration) =>
      SynchronousFuture(this);

  @override
  ImageStreamCompleter loadImage(_Tile key, ImageDecoderCallback decode) =>
      OneFrameImageStreamCompleter(_info);
}

/// Two arrivals of line 3708 and one disrupted line, 5 and 20 minutes after
/// [now].
NearbyTransport nearbyTransport(DateTime now, {bool disrupted = true}) =>
    NearbyTransport(
      operator: 'Carris Metropolitana',
      updatedAt: now,
      lines: [
        LineArrivals(
          line: '3708',
          headsign: 'Costa da Caparica (Terminal)',
          stopName: 'Cais do Sodré',
          next: [
            now.add(const Duration(minutes: 5)),
            now.add(const Duration(minutes: 20)),
          ],
        ),
        if (disrupted)
          LineArrivals(
            line: '1528',
            headsign: 'Queluz',
            stopName: 'Cais do Sodré',
            next: [now.add(const Duration(minutes: 9))],
            disruption: '1528 | Alteração de Horário',
          ),
      ],
    );
