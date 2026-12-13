import 'dart:async';
import 'dart:convert';
import 'dart:developer' as developer;

import 'package:flutter/foundation.dart';
import 'package:http/http.dart' as http;
import 'package:latlong2/latlong.dart';

/// How the participant travels to the venue.
enum TravelMode { walk, car }

/// A route from where the participant is to the venue.
class RouteEstimate {
  const RouteEstimate({
    required this.distanceMeters,
    required this.duration,
    required this.path,
  });

  final double distanceMeters;
  final Duration duration;

  /// The points of the route, from the participant to the venue.
  final List<LatLng> path;
}

/// The routing provider failed or sent something unreadable.
class RoutingException implements Exception {
  const RoutingException(this.code);

  /// `UNAVAILABLE` or `INVALID`.
  final String code;

  @override
  String toString() => 'RoutingException($code)';
}

/// The route between two points (technical design, Maps and Transport). The
/// app asks the provider directly; the participant's position is sent only
/// after they agreed, and Crowded never keeps it.
abstract interface class RoutingApi {
  Future<RouteEstimate> route(LatLng from, LatLng to, TravelMode mode);
}

/// OpenStreetMap's public OSRM servers, one per travel mode, at most one
/// request per second as their policy asks (ADR 0023).
class HttpRoutingApi implements RoutingApi {
  HttpRoutingApi({
    required this._client,
    this.baseUrl = 'https://routing.openstreetmap.de',
    this.timeout = const Duration(seconds: 8),
    this.minInterval = const Duration(seconds: 1),
  });

  final http.Client _client;
  final String baseUrl;
  final Duration timeout;

  /// The least time between two requests.
  final Duration minInterval;

  DateTime? _lastRequest;

  @override
  Future<RouteEstimate> route(LatLng from, LatLng to, TravelMode mode) async {
    final profile = switch (mode) {
      TravelMode.walk => 'routed-foot',
      TravelMode.car => 'routed-car',
    };
    final url = Uri.parse(
      '$baseUrl/$profile/route/v1/driving/'
      '${from.longitude},${from.latitude};${to.longitude},${to.latitude}'
      '?overview=full&geometries=geojson',
    );
    final last = _lastRequest;
    if (last != null) {
      final wait = minInterval - DateTime.now().difference(last);
      if (wait > Duration.zero) await Future<void>.delayed(wait);
    }
    _lastRequest = DateTime.now();
    final http.Response response;
    try {
      response = await _client
          .get(
            url,
            // A browser sets its own; the policy asks apps to name theirs.
            headers: kIsWeb ? null : {'User-Agent': 'Crowded participant app'},
          )
          .timeout(timeout);
    } on Object catch (error) {
      developer.log('Route request failed', error: error);
      throw const RoutingException('UNAVAILABLE');
    }
    if (response.statusCode != 200) {
      developer.log('Routing answered ${response.statusCode}');
      throw const RoutingException('UNAVAILABLE');
    }
    final estimate = _estimate(response.bodyBytes);
    if (estimate == null) {
      developer.log('Routing sent a route that cannot be read');
      throw const RoutingException('INVALID');
    }
    return estimate;
  }

  RouteEstimate? _estimate(List<int> body) {
    final Object? json;
    try {
      json = jsonDecode(utf8.decode(body));
    } on FormatException {
      return null;
    }
    if (json is! Map<String, dynamic> || json['code'] != 'Ok') return null;
    final routes = json['routes'];
    if (routes is! List || routes.isEmpty) return null;
    final route = routes.first;
    if (route is! Map<String, dynamic>) return null;
    final distance = route['distance'];
    final duration = route['duration'];
    final geometry = route['geometry'];
    if (distance is! num || duration is! num || geometry is! Map) return null;
    final coordinates = geometry['coordinates'];
    if (coordinates is! List || coordinates.length < 2) return null;
    final path = <LatLng>[];
    for (final point in coordinates) {
      if (point is! List || point.length < 2) return null;
      final lon = point[0];
      final lat = point[1];
      if (lon is! num || lat is! num) return null;
      path.add(LatLng(lat.toDouble(), lon.toDouble()));
    }
    return RouteEstimate(
      distanceMeters: distance.toDouble(),
      duration: Duration(seconds: duration.round()),
      path: path,
    );
  }
}
