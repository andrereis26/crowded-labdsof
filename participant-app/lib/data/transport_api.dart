import 'dart:async';
import 'dart:convert';
import 'dart:developer' as developer;

import 'package:http/http.dart' as http;
import 'package:latlong2/latlong.dart';

/// Why the operator's data could not be used: `UNAVAILABLE` when it did not
/// answer in time or answered with an error, `INVALID` when what it sent
/// cannot be read.
class TransportException implements Exception {
  const TransportException(this.code);

  final String code;

  @override
  String toString() => 'TransportException($code)';
}

/// One line that serves a stop near the venue, with its next arrivals.
class LineArrivals {
  const LineArrivals({
    required this.line,
    required this.headsign,
    required this.stopName,
    required this.next,
    this.disruption,
  });

  /// "3708".
  final String line;

  /// Where the vehicle is going ("Costa da Caparica (Terminal)").
  final String headsign;

  /// The stop near the venue where it arrives.
  final String stopName;

  /// The next arrivals, soonest first.
  final List<DateTime> next;

  /// What the operator says about the line ("1528 | Alteração de Horário");
  /// null when it reports nothing.
  final String? disruption;
}

/// What the operator reports around a venue.
class NearbyTransport {
  const NearbyTransport({
    required this.operator,
    required this.lines,
    required this.updatedAt,
    this.generalDisruptions = const [],
  });

  /// "Carris Metropolitana": the source shown with the data.
  final String operator;
  final List<LineArrivals> lines;

  /// Disruptions that name a stop near the venue and no line.
  final List<String> generalDisruptions;
  final DateTime updatedAt;

  /// No stop of the operator is near the venue.
  bool get isEmpty => lines.isEmpty && generalDisruptions.isEmpty;
}

/// The transport operator's open data (technical design, Maps and
/// Transport): the app asks it directly, never through Crowded's backend.
abstract interface class TransportApi {
  /// Arrivals at the stops around [venue] from [now] on, and the
  /// disruptions the operator reports for them.
  Future<NearbyTransport> near(LatLng venue);
}

/// Carris Metropolitana's open API: its stops, the arrivals at a stop and
/// its GTFS Realtime service alerts, in JSON, without a key.
class HttpTransportApi implements TransportApi {
  HttpTransportApi({
    required this._client,
    DateTime Function()? clock,
    this.baseUrl = 'https://api.carrismetropolitana.pt/v2',
    this.timeout = const Duration(seconds: 8),
    this.stopsTimeout = const Duration(seconds: 30),
    this.radiusMeters = 500,
    this.maxStops = 4,
    this.maxLines = 4,
    this.arrivalsPerLine = 2,
  }) : _clock = clock ?? DateTime.now;

  /// The operator shown as the source.
  static const operatorName = 'Carris Metropolitana';

  final http.Client _client;
  final DateTime Function() _clock;
  final String baseUrl;

  /// Each request's time limit, short so a slow operator does not hold the
  /// page.
  final Duration timeout;

  /// The limit for the list of every stop, which is large.
  final Duration stopsTimeout;

  /// Every stop, read once and kept: the list barely changes and is large.
  List<_Stop>? _allStops;

  /// How far from the venue a stop still counts.
  final double radiusMeters;
  final int maxStops;
  final int maxLines;
  final int arrivalsPerLine;

  @override
  Future<NearbyTransport> near(LatLng venue) async {
    final now = _clock();
    final stops = _stopsNear(venue, await _stops());
    if (stops.isEmpty) {
      return NearbyTransport(operator: operatorName, lines: [], updatedAt: now);
    }
    // The alerts are optional: without them the arrivals are still right.
    final alerts = await _alerts(now);
    final byLine = <String, LineArrivals>{};
    for (final stop in stops) {
      final arrivals = await _getList('/arrivals/by_stop/${stop.id}');
      for (final arrival in arrivals) {
        final item = _arrival(arrival, now);
        if (item == null) continue;
        final key = '${item.line} ${item.headsign}';
        final known = byLine[key];
        if (known == null) {
          byLine[key] = LineArrivals(
            line: item.line,
            headsign: item.headsign,
            stopName: stop.name,
            next: [item.at],
            disruption: alerts.forLine(item.line),
          );
        } else if (known.stopName == stop.name &&
            known.next.length < arrivalsPerLine) {
          known.next.add(item.at);
        }
      }
    }
    final lines = [for (final line in byLine.values) line..next.sort()]
      ..sort((a, b) => a.next.first.compareTo(b.next.first));
    return NearbyTransport(
      operator: operatorName,
      lines: lines.take(maxLines).toList(),
      generalDisruptions: alerts.forStops({for (final s in stops) s.id}),
      updatedAt: now,
    );
  }

  Future<List<_Stop>> _stops() async {
    final known = _allStops;
    if (known != null) return known;
    final items = await _getList('/stops', limit: stopsTimeout);
    return _allStops = [for (final item in items) ?_stop(item)];
  }

  List<_Stop> _stopsNear(LatLng venue, List<_Stop> stops) {
    const distance = Distance();
    final found = <(_Stop, double)>[];
    for (final stop in stops) {
      final meters = distance.as(LengthUnit.Meter, venue, stop.point);
      if (meters <= radiusMeters) found.add((stop, meters));
    }
    found.sort((a, b) => a.$2.compareTo(b.$2));
    return [for (final (stop, _) in found.take(maxStops)) stop];
  }

  _Stop? _stop(Object? item) {
    if (item is! Map<String, dynamic>) return _rejected('stop', item);
    final id = item['id'];
    final lat = item['lat'];
    final lon = item['lon'];
    if (id is! String || lat is! num || lon is! num) {
      return _rejected('stop', item);
    }
    final lines = item['line_ids'];
    // A stop no line serves has no arrivals to show.
    if (lines is List && lines.isEmpty) return null;
    return _Stop(
      id,
      (item['long_name'] as String?) ?? (item['tts_name'] as String?) ?? id,
      LatLng(lat.toDouble(), lon.toDouble()),
    );
  }

  _Arrival? _arrival(Object? item, DateTime now) {
    if (item is! Map<String, dynamic>) return _rejected('arrival', item);
    final line = item['line_id'];
    final headsign = item['headsign'];
    // The estimate follows the vehicle; the timetable is the fallback.
    final unix =
        item['estimated_arrival_unix'] ?? item['scheduled_arrival_unix'];
    if (line is! String || headsign is! String || unix is! num) {
      return _rejected('arrival', item);
    }
    final at = DateTime.fromMillisecondsSinceEpoch(unix.toInt() * 1000);
    // Today's list also holds the arrivals that already happened.
    if (at.isBefore(now)) return null;
    return _Arrival(_lineNumber(line), headsign, at);
  }

  Future<_Alerts> _alerts(DateTime now) async {
    final List<Object?> items;
    try {
      items = await _getList('/alerts');
    } on TransportException {
      return _Alerts(const []);
    }
    final active = <_Alert>[];
    for (final item in items) {
      if (item is! Map<String, dynamic>) {
        _rejected('alert', item);
        continue;
      }
      final title = _translated(item['header_text']);
      final entities = item['informed_entity'];
      if (title == null || entities is! List) {
        _rejected('alert', item);
        continue;
      }
      if (!_isActive(item['active_period'], now)) continue;
      final lines = <String>{};
      final stops = <String>{};
      for (final entity in entities.whereType<Map<String, dynamic>>()) {
        final route = entity['route_id'];
        if (route is String) lines.add(_lineNumber(route.split('_').first));
        final stop = entity['stop_id'];
        if (stop is String) stops.add(stop);
      }
      active.add(_Alert(title, lines, stops));
    }
    return _Alerts(active);
  }

  bool _isActive(Object? periods, DateTime now) {
    if (periods is! List || periods.isEmpty) return true;
    final seconds = now.millisecondsSinceEpoch ~/ 1000;
    for (final period in periods.whereType<Map<String, dynamic>>()) {
      final start = period['start'];
      final end = period['end'];
      if ((start is! num || start <= seconds) &&
          (end is! num || end >= seconds)) {
        return true;
      }
    }
    return false;
  }

  String? _translated(Object? text) {
    if (text is! Map<String, dynamic>) return null;
    final translations = text['translation'];
    if (translations is! List) return null;
    String? first;
    for (final item in translations.whereType<Map<String, dynamic>>()) {
      final value = item['text'];
      if (value is! String || value.trim().isEmpty) continue;
      final text = _repaired(value.trim());
      if (item['language'] == 'pt') return text;
      first ??= text;
    }
    return first;
  }

  /// Some alerts reach us as UTF-8 read as Latin-1 ("HorÃ¡rio"); they are
  /// turned back, and a text that was fine is left as it is.
  String _repaired(String text) {
    if (!text.contains('Ã') && !text.contains('Â')) return text;
    try {
      return utf8.decode(latin1.encode(text));
    } on Object {
      return text;
    }
  }

  Future<List<Object?>> _getList(String path, {Duration? limit}) async {
    final http.Response response;
    try {
      response = await _client
          .get(Uri.parse('$baseUrl$path'))
          .timeout(limit ?? timeout);
    } on Object catch (error) {
      developer.log('Transport request failed: $path', error: error);
      throw const TransportException('UNAVAILABLE');
    }
    if (response.statusCode != 200) {
      developer.log('Transport answered ${response.statusCode}: $path');
      throw const TransportException('UNAVAILABLE');
    }
    final Object? body;
    try {
      body = jsonDecode(utf8.decode(response.bodyBytes));
    } on FormatException {
      developer.log('Transport sent something that is not JSON: $path');
      throw const TransportException('INVALID');
    }
    if (body is! List) {
      developer.log('Transport sent no list: $path');
      throw const TransportException('INVALID');
    }
    return body;
  }

  /// Invalid records are left out and logged, never shown.
  T? _rejected<T>(String kind, Object? item) {
    developer.log('Transport $kind rejected: $item');
    return null;
  }
}

/// "[YA15B]3708" is line 3708 of one of the operator's companies.
String _lineNumber(String id) => id.replaceFirst(RegExp(r'^\[[^\]]*\]'), '');

class _Stop {
  const _Stop(this.id, this.name, this.point);

  final String id;
  final String name;
  final LatLng point;
}

class _Arrival {
  const _Arrival(this.line, this.headsign, this.at);

  final String line;
  final String headsign;
  final DateTime at;
}

class _Alert {
  const _Alert(this.title, this.lines, this.stops);

  final String title;
  final Set<String> lines;
  final Set<String> stops;
}

class _Alerts {
  _Alerts(this.items);

  final List<_Alert> items;

  String? forLine(String line) {
    for (final alert in items) {
      if (alert.lines.contains(line)) return alert.title;
    }
    return null;
  }

  /// The alerts that name one of [stops] and no line.
  List<String> forStops(Set<String> stops) => [
    for (final alert in items)
      if (alert.lines.isEmpty && alert.stops.any(stops.contains)) alert.title,
  ];
}
