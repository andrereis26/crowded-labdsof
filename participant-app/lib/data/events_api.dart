import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter/painting.dart';
import 'package:http/http.dart' as http;
import 'package:latlong2/latlong.dart';

import 'auth_api.dart';
import '../ui/ui.dart' show ConfidenceLevel, CrowdLevel;
import '../utils/pt_format.dart';
import 'models.dart';
import 'notifications_api.dart' show ServerSentEvents;

/// A refusal from Core, with its error code (`NOT_CONNECTED`,
/// `EVENT_NOT_FOUND`, `UNAUTHORIZED`), `NETWORK` when Core could not be
/// reached, or `HTTP_<status>` without a code.
class EventsException implements Exception {
  const EventsException(this.code);

  final String code;

  /// The participant may no longer see the event: it is gone, or they left.
  bool get noLongerVisible =>
      code == 'NOT_CONNECTED' || code == 'EVENT_NOT_FOUND';

  @override
  String toString() => 'EventsException($code)';
}

/// An event's page and change history as Core sends them (API Outline,
/// journey 3).
abstract interface class EventsApi {
  /// `GET /events/{eventId}`.
  Future<EventPage> page(String eventId);

  /// `GET /events/{eventId}/changes`, newest first.
  Future<List<CoreChange>> changes(String eventId);

  /// `GET /events/{eventId}/live`: the page now, then again after each
  /// change, until the server closes the stream or the subscription is
  /// cancelled. Fails with an [EventsException] when it cannot be opened
  /// or drops.
  Stream<EventPage> live(String eventId);

  /// `GET /events/{eventId}/image`: the event's image, fetched in the session,
  /// which an image widget cannot send on Android and iOS.
  Future<Uint8List> image(String eventId);

  /// `GET /events/{eventId}/surveys`: the organization's requests, newest
  /// first, with the participant's own answers.
  Future<List<Survey>> surveys(String eventId);

  /// `PUT /surveys/{surveyId}/response`: answers a request, or changes the
  /// answer; returns the answer as Core saved it.
  Future<String> answerSurvey(String surveyId, String answer);
}

/// What `GET /events/{eventId}` says about an event.
class EventPage {
  const EventPage({
    required this.id,
    required this.name,
    required this.status,
    required this.start,
    required this.venueName,
    required this.district,
    this.address,
    this.location,
    required this.organization,
    this.isPublic = false,
    this.doorsOpen,
    this.end,
    this.latestChange,
    this.venueStatus,
    this.alerts = const [],
    this.weather,
    this.warnings = const [],
    this.imageUpdatedAt,
    this.queuePoints = const [],
    this.venueRadiusMeters = 500,
    this.estimates = const [],
  });

  final String id;
  final String name;
  final EventStatus status;

  /// When its image was uploaded; null when it has none.
  final DateTime? imageUpdatedAt;
  final DateTime start;
  final DateTime? doorsOpen;
  final DateTime? end;
  final String venueName;
  final String district;

  /// The venue's address and coordinates, when Core has them.
  final String? address;
  final LatLng? location;

  /// The organization's name: the source of every detail.
  final String organization;

  /// Every queue point of the event, for a queue report.
  final List<String> queuePoints;

  /// How far from the venue a participant may report.
  final int venueRadiusMeters;

  /// What participants report and others confirmed, the most recently
  /// updated first.
  final List<ParticipantEstimate> estimates;

  /// Joined with an access code rather than a ticket.
  final bool isPublic;
  final CoreChange? latestChange;

  /// The crowd level the organization published; null before the first.
  final VenueStatus? venueStatus;

  /// The alerts the organization sent and has not resolved, newest first.
  /// Shown even to a participant who turned their notifications off.
  final List<EventAlert> alerts;

  /// IPMA's forecast for the event's first day it has; null before IPMA
  /// forecasts it.
  final WeatherInfo? weather;

  /// IPMA's warnings for the district during the event, most severe first.
  final List<WeatherWarning> warnings;
}

/// An official change as Core sends it, before the app words it.
class CoreChange {
  const CoreChange({
    required this.id,
    required this.type,
    required this.previousValue,
    required this.newValue,
    required this.publisher,
    required this.publishedAt,
    this.provenance,
    this.ticketStillValid,
    this.refundInfo,
    this.message,
    this.severity = Severity.information,
  });

  final String id;

  /// `POSTPONEMENT`, `TIME_CHANGE`, `VENUE_CHANGE` or `CANCELLATION`.
  final String type;
  final Map<String, dynamic> previousValue;
  final Map<String, dynamic> newValue;
  final String publisher;
  final DateTime publishedAt;

  /// The origin Core sent, or null when it was missing or unknown.
  final Provenance? provenance;

  /// Where the change comes from: the origin Core sent, or the organization's
  /// at [publishedAt].
  Provenance get source =>
      provenance ?? Provenance.organization(publishedAt, name: publisher);

  final bool? ticketStillValid;
  final String? refundInfo;
  final String? message;

  /// How much the change matters.
  final Severity severity;
}

/// [EventsApi] over HTTP, with the session's client ([AuthApi.client]),
/// which sends the token or the cookies.
class HttpEventsApi implements EventsApi {
  HttpEventsApi({http.Client Function()? client, String baseUrl = apiBaseUrl})
    : _client = client ?? http.Client.new,
      _base = Uri.base.resolve(baseUrl.endsWith('/') ? baseUrl : '$baseUrl/');

  final http.Client Function() _client;
  final Uri _base;

  @override
  Future<EventPage> page(String eventId) async {
    final body = await _call('events/${Uri.encodeComponent(eventId)}');
    final page = body is Map<String, dynamic> ? eventPageFromJson(body) : null;
    if (page == null) throw const EventsException('INVALID_RESPONSE');
    return page;
  }

  @override
  Future<List<CoreChange>> changes(String eventId) async {
    final body = await _call('events/${Uri.encodeComponent(eventId)}/changes');
    if (body is! List) throw const EventsException('INVALID_RESPONSE');
    return [
      for (final item in body.whereType<Map<String, dynamic>>())
        ?coreChangeFromJson(item),
    ];
  }

  @override
  Future<Uint8List> image(String eventId) async {
    final client = _client();
    try {
      final response = await _send(
        client,
        http.Request(
          'GET',
          _base.resolve('events/${Uri.encodeComponent(eventId)}/image'),
        ),
      );
      try {
        return await response.stream.toBytes();
      } on Exception {
        throw const EventsException('NETWORK');
      }
    } finally {
      client.close();
    }
  }

  @override
  Future<List<Survey>> surveys(String eventId) async {
    final body = await _call('events/${Uri.encodeComponent(eventId)}/surveys');
    if (body is! List) throw const EventsException('INVALID_RESPONSE');
    return [
      for (final item in body.whereType<Map<String, dynamic>>())
        ?surveyFromJson(item, eventId),
    ];
  }

  @override
  Future<String> answerSurvey(String surveyId, String answer) async {
    final body = await _call(
      'surveys/${Uri.encodeComponent(surveyId)}/response',
      method: 'PUT',
      json: {'answer': answer},
    );
    final saved = body is Map<String, dynamic> ? body['answer'] : null;
    if (saved is! String) throw const EventsException('INVALID_RESPONSE');
    return saved;
  }

  @override
  Stream<EventPage> live(String eventId) {
    final client = _client();
    late final StreamController<EventPage> controller;
    StreamSubscription<String>? lines;
    controller = StreamController<EventPage>(
      onListen: () async {
        try {
          final request = http.Request(
            'GET',
            _base.resolve('events/${Uri.encodeComponent(eventId)}/live'),
          )..headers['Accept'] = 'text/event-stream';
          final response = await _send(client, request);
          if (controller.isClosed) return;
          final parser = ServerSentEvents();
          lines = response.stream
              .transform(utf8.decoder)
              .transform(const LineSplitter())
              .listen(
                (line) {
                  final event = parser.add(line);
                  if (event == null || event.name != 'event') return;
                  final page = _pageFrom(event.data);
                  if (page != null) controller.add(page);
                },
                onError: (Object error) {
                  controller.addError(const EventsException('NETWORK'));
                  controller.close();
                },
                onDone: controller.close,
                cancelOnError: true,
              );
        } on EventsException catch (e) {
          controller.addError(e);
          await controller.close();
        }
      },
      onCancel: () async {
        await lines?.cancel();
        client.close();
      },
    );
    return controller.stream;
  }

  /// A page sent on the stream; a malformed one is skipped, as the next
  /// change sends the page again.
  static EventPage? _pageFrom(String data) {
    try {
      final json = jsonDecode(data);
      return json is Map<String, dynamic> ? eventPageFromJson(json) : null;
    } on FormatException {
      return null;
    }
  }

  /// Calls Core and reads its JSON answer; [json] is sent as the body.
  Future<Object?> _call(
    String path, {
    String method = 'GET',
    Map<String, Object?>? json,
  }) async {
    final client = _client();
    try {
      final request = http.Request(method, _base.resolve(path));
      if (json != null) {
        request
          ..headers['Content-Type'] = 'application/json'
          ..body = jsonEncode(json);
      }
      final response = await _send(client, request);
      final String text;
      try {
        text = await response.stream.bytesToString();
      } on Exception {
        throw const EventsException('NETWORK');
      }
      try {
        return text.isEmpty ? null : jsonDecode(text);
      } on FormatException {
        throw const EventsException('INVALID_RESPONSE');
      }
    } finally {
      client.close();
    }
  }

  /// Sends [request] in the session; an answer other than 2xx becomes an
  /// [EventsException] with Core's error code.
  Future<http.StreamedResponse> _send(
    http.Client client,
    http.Request request,
  ) async {
    final http.StreamedResponse response;
    try {
      response = await client.send(request);
    } on Exception {
      throw const EventsException('NETWORK');
    }
    if (response.statusCode >= 200 && response.statusCode < 300) {
      return response;
    }
    if (response.statusCode == 401) {
      await response.stream.drain<void>().catchError((Object _) {});
      throw const EventsException('UNAUTHORIZED');
    }
    String? code;
    try {
      final body = jsonDecode(await response.stream.bytesToString());
      if (body is Map<String, dynamic> && body['code'] is String) {
        code = body['code'] as String;
      }
    } on Exception {
      // No problem details: the status says enough.
    }
    throw EventsException(code ?? 'HTTP_${response.statusCode}');
  }
}

String? _text(Object? value) =>
    value is String && value.trim().isNotEmpty ? value.trim() : null;

/// The point of a latitude and a longitude Core sent, or null when either is
/// missing or outside the Earth.
LatLng? _coordinates(Object? latitude, Object? longitude) {
  if (latitude is! num || longitude is! num) return null;
  if (latitude.abs() > 90 || longitude.abs() > 180) return null;
  return LatLng(latitude.toDouble(), longitude.toDouble());
}

/// The page in [json], or null when a required field is missing.
EventPage? eventPageFromJson(Map<String, dynamic> json) {
  final id = json['id'];
  final name = json['name'];
  final start = _instant(json['startDateTime']);
  final venue = json['venue'];
  final organization = json['organization'];
  if (id is! String ||
      name is! String ||
      start == null ||
      venue is! Map<String, dynamic> ||
      organization is! Map<String, dynamic>) {
    return null;
  }
  final queuePoints = json['queuePoints'];
  final radius = json['venueRadiusMeters'];
  final latest = json['latestChange'];
  final organizationName = organization['name'] as String? ?? 'Organização';
  final alerts = json['activeAlerts'];
  return EventPage(
    id: id,
    name: name,
    status: eventStatusFromCore(json['status']),
    start: start,
    doorsOpen: _instant(json['doorsOpenAt']),
    end: _instant(json['endDateTime']),
    venueName: venue['name'] as String? ?? '',
    district: venue['district'] as String? ?? '',
    address: _text(venue['address']),
    location: _coordinates(venue['latitude'], venue['longitude']),
    organization: organizationName,
    isPublic: json['type'] == 'PUBLIC',
    imageUpdatedAt: _instant(json['imageUpdatedAt']),
    queuePoints: [if (queuePoints is List) ...queuePoints.whereType<String>()],
    venueRadiusMeters: radius is int ? radius : 500,
    latestChange: latest is Map<String, dynamic>
        ? coreChangeFromJson(latest)
        : null,
    venueStatus: venueStatusFromJson(json),
    alerts: [
      if (alerts is List)
        for (final item in alerts.whereType<Map<String, dynamic>>())
          ?eventAlertFromJson(item, publisher: organizationName),
    ],
    weather: weatherFromJson(json),
    warnings: weatherWarningsFromJson(json),
    estimates: estimatesFromJson(json),
  );
}

/// The forecast of the first day on Core's event [page], worded for P5,
/// with IPMA's update time; null when there is none it can read.
WeatherInfo? weatherFromJson(Map<String, dynamic> page) {
  final weather = page['weather'];
  final forecast = weather is Map<String, dynamic> ? weather['forecast'] : null;
  if (forecast is! List) return null;
  for (final day in forecast.whereType<Map<String, dynamic>>()) {
    final conditions = day['conditions'];
    final min = day['minTemperature'];
    final max = day['maxTemperature'];
    final rain = day['precipitationProbability'];
    final at = provenanceFromJson(day['provenance'])?.updatedAt;
    if (conditions is! String ||
        min is! num ||
        max is! num ||
        rain is! num ||
        at == null) {
      continue;
    }
    return WeatherInfo(
      summary: '${max.round()}° · $conditions',
      detail:
          'Mínima de ${min.round()}° · ${rain.round()}% de probabilidade '
          'de chuva',
      updatedAt: at,
      icon: weatherIconFor(conditions, rain),
    );
  }
  return null;
}

/// Rain for a wet forecast, a cloud for a grey one, the sun otherwise.
WeatherIcon weatherIconFor(String conditions, num rainChance) {
  final text = conditions.toLowerCase();
  const wet = ['chuv', 'aguaceiro', 'trovoada', 'granizo', 'neve'];
  const grey = ['nublado', 'encoberto', 'nevoeiro', 'neblina', 'nebulosidade'];
  if (rainChance >= 50 || wet.any(text.contains)) return WeatherIcon.rain;
  if (grey.any(text.contains)) return WeatherIcon.cloud;
  return WeatherIcon.sun;
}

/// The IPMA warnings on Core's event [page], most severe first.
List<WeatherWarning> weatherWarningsFromJson(Map<String, dynamic> page) {
  final weather = page['weather'];
  final warnings = weather is Map<String, dynamic> ? weather['warnings'] : null;
  return [
    if (warnings is List)
      for (final item in warnings.whereType<Map<String, dynamic>>())
        ?weatherWarningFromJson(item),
  ];
}

/// An IPMA warning as Core sends it, or null when its level, type or times
/// are missing or unknown to this version. Its time is when Crowded saw it.
WeatherWarning? weatherWarningFromJson(Map<String, dynamic> json) {
  final level = switch (json['level']) {
    'YELLOW' => WarningLevel.yellow,
    'ORANGE' => WarningLevel.orange,
    'RED' => WarningLevel.red,
    _ => null,
  };
  final type = json['awarenessType'];
  final issuedAt = provenanceFromJson(json['provenance'])?.updatedAt;
  final until = _instant(json['endTime']);
  if (level == null || type is! String || issuedAt == null || until == null) {
    return null;
  }
  return WeatherWarning(
    level: level,
    title: type,
    detail: stringFromJson(json['description']),
    issuedAt: issuedAt,
    until: until,
  );
}

/// An active alert as Core sends it, or null when a required field is
/// missing. A critical one is urgent.
EventAlert? eventAlertFromJson(
  Map<String, dynamic> json, {
  String publisher = 'Organização',
}) {
  final message = json['message'];
  final sentAt = _instant(json['sentAt']);
  if (message is! String || sentAt == null) return null;
  final severity = severityFromCore(json['severity']);
  final origin = provenanceFromJson(json['provenance']);
  return EventAlert(
    message: message,
    publisher: origin?.name ?? publisher,
    sentAt: sentAt,
    provenance: origin,
    urgent: severity == Severity.critical,
    severity: severity,
  );
}

/// The origin in Core's `provenance`, or null when its type, name or time is
/// missing or unknown to this version.
Provenance? provenanceFromJson(Object? json) {
  if (json is! Map<String, dynamic>) return null;
  final type = switch (json['sourceType']) {
    'OFFICIAL_SOURCE' => SourceType.official,
    'ORGANIZATION' => SourceType.organization,
    'PARTICIPANT_ESTIMATE' => SourceType.estimate,
    'AI_GENERATED' => SourceType.ai,
    'EXTERNAL_SERVICE' => SourceType.external,
    _ => null,
  };
  final name = stringFromJson(json['sourceName']);
  final updatedAt = _instant(json['lastUpdatedAt']);
  if (type == null || name == null || updatedAt == null) return null;
  return Provenance(
    type: type,
    name: name,
    updatedAt: updatedAt,
    confirmed: json['confirmed'] != false,
    stale: json['stale'] == true,
    staleAt: _instant(json['staleAt']),
  );
}

/// The estimates on Core's event [page]. One whose category, level or time
/// this version does not know is left out. Core sends no description, so the
/// title says what was reported from its category and detail.
List<ParticipantEstimate> estimatesFromJson(Map<String, dynamic> page) {
  final list = page['estimates'];
  if (list is! List) return const [];
  return [
    for (final item in list.whereType<Map<String, dynamic>>())
      ?estimateFromJson(item),
  ];
}

/// The estimate in [json], or null when something required is missing.
ParticipantEstimate? estimateFromJson(Map<String, dynamic> json) {
  final category = ReportCategory.values
      .where((c) => c.code == json['categoryCode'])
      .firstOrNull;
  final confidence = switch (json['confidenceLevel']) {
    'LOW' => ConfidenceLevel.low,
    'MEDIUM' => ConfidenceLevel.medium,
    'HIGH' => ConfidenceLevel.high,
    _ => null,
  };
  final reportedAt = _instant(json['reportedAt']);
  final counts = json['confirmations'];
  final source = provenanceFromJson(json['provenance']);
  if (category == null ||
      confidence == null ||
      reportedAt == null ||
      counts is! Map<String, dynamic> ||
      counts['yes'] is! int ||
      counts['no'] is! int) {
    return null;
  }
  final queuePoint = stringFromJson(json['reportedQueuePoint']);
  final minutes = json['reportedWaitMinutes'];
  final crowd = switch (json['reportedCrowdLevel']) {
    'LOW' => CrowdLevel.low,
    'MODERATE' => CrowdLevel.moderate,
    'HIGH' => CrowdLevel.high,
    'FULL' => CrowdLevel.full,
    _ => null,
  };
  final title = switch (category) {
    ReportCategory.crowd when crowd != null =>
      crowd == CrowdLevel.full
          ? 'Lotação completa'
          : 'Lotação ${crowd.label.toLowerCase()}',
    ReportCategory.queue when queuePoint != null =>
      'Fila ${_prepositionFor(queuePoint)} $queuePoint'
          '${minutes is int ? ' · $minutes min' : ''}',
    ReportCategory.accessibility => 'Barreira de acessibilidade',
    ReportCategory.venueProblem => 'Problema reportado no recinto',
    _ => category.label,
  };
  return ParticipantEstimate(
    title: title,
    category: category,
    reportedAt: reportedAt,
    confirmed: counts['yes'] as int,
    denied: counts['no'] as int,
    confidence: confidence,
    lastConfirmedAt: _instant(counts['lastConfirmedAt']),
    queuePoint: queuePoint,
    source: source,
  );
}

/// The crowd level and queue times on Core's event [page], or null when it
/// has neither. One whose value or time is missing or unknown to this
/// version is left out.
VenueStatus? venueStatusFromJson(Map<String, dynamic> page) {
  final crowd = page['crowd'];
  final level = crowd is Map<String, dynamic>
      ? switch (crowd['level']) {
          'LOW' => CrowdLevel.low,
          'MODERATE' => CrowdLevel.moderate,
          'HIGH' => CrowdLevel.high,
          'FULL' => CrowdLevel.full,
          _ => null,
        }
      : null;
  final crowdSource = crowd is Map<String, dynamic>
      ? provenanceFromJson(crowd['provenance'])
      : null;
  final hasCrowd = level != null && crowdSource != null;

  final queues = <QueueTime>[];
  Provenance? queuesSource;
  for (final queue in page['queues'] is List ? page['queues'] as List : []) {
    if (queue is! Map<String, dynamic>) continue;
    final place = queue['pointName'];
    final minutes = queue['waitMinutes'];
    final source = provenanceFromJson(queue['provenance']);
    if (place is! String || minutes is! int || source == null) continue;
    queues.add(QueueTime(place: place, minutes: minutes, source: source));
    // The oldest, so the panel never shows the times as fresher than they are.
    if (queuesSource == null ||
        source.updatedAt.isBefore(queuesSource.updatedAt)) {
      queuesSource = source;
    }
  }

  if (!hasCrowd && queues.isEmpty) return null;
  return VenueStatus(
    crowdLevel: hasCrowd ? level : null,
    crowd: hasCrowd ? crowdSource : null,
    queues: queues,
    queuesSource: queuesSource,
  );
}

/// The change in [json], or null when a required field is missing.
CoreChange? coreChangeFromJson(Map<String, dynamic> json) {
  final id = json['id'];
  final type = json['type'];
  final provenance = json['provenance'];
  final publishedAt = provenance is Map<String, dynamic>
      ? _instant(provenance['lastUpdatedAt'])
      : null;
  if (id is! String || type is! String || publishedAt == null) return null;
  final previous = json['previousValue'];
  final next = json['newValue'];
  return CoreChange(
    id: id,
    type: type,
    previousValue: previous is Map<String, dynamic> ? previous : const {},
    newValue: next is Map<String, dynamic> ? next : const {},
    publisher:
        stringFromJson((provenance as Map<String, dynamic>)['sourceName']) ??
        'Organização',
    publishedAt: publishedAt,
    provenance: provenanceFromJson(provenance),
    ticketStillValid: switch (json['ticketStillValid']) {
      final bool valid => valid,
      _ => null,
    },
    refundInfo: stringFromJson(json['refundInfo']),
    message: stringFromJson(json['message']),
    severity: severityFromCore(json['severity']),
  );
}

/// Core's classification of a change or an alert.
Severity severityFromCore(Object? severity) => switch (severity) {
  'CRITICAL' => Severity.critical,
  'WARNING' => Severity.warning,
  _ => Severity.information,
};

/// The app has no status of its own for an event in progress or over: it
/// reads the schedule for that.
EventStatus eventStatusFromCore(Object? status) => switch (status) {
  'POSTPONED' => EventStatus.postponed,
  'CANCELLED' => EventStatus.cancelled,
  'RELOCATED' => EventStatus.relocated,
  _ => EventStatus.scheduled,
};

/// A request of the organization as Core sends it, or null when it lacks
/// what the screen needs.
Survey? surveyFromJson(Map<String, dynamic> json, String eventId) {
  final id = json['id'];
  final text = _text(json['text']);
  final publishedAt = _instant(json['publishedAt']);
  final type = switch (json['type']) {
    'CONFIRMATION' => SurveyType.confirmation,
    'CHOICE' => SurveyType.choice,
    'IDEA' => SurveyType.idea,
    _ => null,
  };
  if (id is! String || text == null || publishedAt == null || type == null) {
    return null;
  }
  final options = json['options'];
  return Survey(
    id: id,
    eventId: eventId,
    type: type,
    text: text,
    options: options is List ? options.whereType<String>().toList() : const [],
    urgent: json['urgent'] == true,
    publishedAt: publishedAt,
    closesAt: _instant(json['closesAt']),
    open: json['open'] != false,
    myAnswer: stringFromJson(json['myAnswer']),
  );
}

DateTime? _instant(Object? value) =>
    value is String ? DateTime.tryParse(value)?.toLocal() : null;

/// A text as Core sends it, or null when it is missing or not a text.
String? stringFromJson(Object? value) => value is String ? value : null;

/// A time as Core sends it, or null when it is missing or not a time.
DateTime? instantFromJson(Object? value) => _instant(value);

/// Pictures for events from Core until the catalog has photos: the same
/// event always gets the same one.
const _arts = [
  EventArt(Color(0xFF2E4A8C), Color(0xFF0F1626)),
  EventArt(Color(0xFF8C4D2E), Color(0xFF26140F)),
  EventArt(Color(0xFF2E8C6B), Color(0xFF0F2620)),
  EventArt(Color(0xFF6B2E8C), Color(0xFF1C0F26)),
];

/// The picture of an event from Core.
EventArt eventArtFor(String id) =>
    _arts[id.codeUnits.fold(0, (a, b) => a + b) % _arts.length];

/// The event as the app shows it, from its page and its history (newest
/// first). Changes of a type this version does not know are left out.
Event eventFromCore(EventPage page, List<CoreChange> history) {
  final changes = [for (final c in history) ?changeFromCore(c)];
  return Event(
    id: page.id,
    name: page.name,
    venue: page.venueName,
    city: page.district,
    district: page.district,
    address: page.address,
    location: page.location,
    start: page.start,
    doorsOpen: page.doorsOpen,
    end: page.end,
    art: eventArtFor(page.id),
    status: page.status,
    organizer: page.organization,
    joinedWithAccessCode: page.isPublic,
    changes: changes,
    updatedAt: (page.latestChange ?? history.firstOrNull)?.publishedAt,
    provenance: (page.latestChange ?? history.firstOrNull)?.source,
    venueStatus: page.venueStatus,
    alerts: page.alerts,
    weather: page.weather,
    warnings: page.warnings,
    imageUpdatedAt: page.imageUpdatedAt,
    reportRadiusMeters: page.venueRadiusMeters,
    estimates: page.estimates,
    places: [
      for (final name in page.queuePoints)
        VenuePlace(name, _prepositionFor(name)),
    ],
  );
}

/// "na Porta A", "no Bar principal": the preposition for a queue point named
/// by its organization.
String _prepositionFor(String name) {
  final first = name.split(' ').first.toLowerCase();
  if (const [
    'porta',
    'bilheteira',
    'entrada',
    'zona',
    'banca',
  ].contains(first)) {
    return 'na';
  }
  if (const ['bar', 'palco', 'wc', 'posto', 'bengaleiro'].contains(first)) {
    return 'no';
  }
  return 'em';
}

/// An official change worded for the history (P6) and its page (P7).
EventChange? changeFromCore(CoreChange change) {
  final message = change.message?.trim();
  final said = message == null || message.isEmpty ? null : message;
  final previousStart = _instant(change.previousValue['startDateTime']);
  final newStart = _instant(change.newValue['startDateTime']);
  final doors = _instant(change.newValue['doorsOpenAt']);
  final (kind, title, description) = switch (change.type) {
    'POSTPONEMENT' => (
      ChangeKind.dateChanged,
      'Data alterada',
      said ?? 'Nova data publicada pela organização.',
    ),
    'TIME_CHANGE' when newStart != null => (
      ChangeKind.timeChanged,
      'Hora alterada',
      said ?? 'Nova hora publicada pela organização.',
    ),
    'TIME_CHANGE' => (
      ChangeKind.timeChanged,
      doors == null ? 'Hora alterada' : 'Portas às ${formatTime(doors)}',
      said ??
          (doors == null
              ? 'Novo horário publicado pela organização.'
              : 'Abertura de portas às ${formatTime(doors)}.'),
    ),
    'VENUE_CHANGE' => (
      ChangeKind.venueChanged,
      'Local alterado',
      said ??
          switch (change.newValue['venueName']) {
            final String venue => 'Agora em $venue.',
            _ => 'Novo local publicado pela organização.',
          },
    ),
    'CANCELLATION' => (
      ChangeKind.cancelled,
      'Evento cancelado',
      said ??
          (change.ticketStillValid == false
              ? 'O bilhete deixa de ser válido.'
              : 'Cancelado pela organização.'),
    ),
    _ => (null, '', ''),
  };
  if (kind == null) return null;
  final refund = change.refundInfo?.trim();
  return EventChange(
    id: change.id,
    kind: kind,
    title: title,
    description: description,
    detectedAt: change.publishedAt,
    publisher: change.publisher,
    provenance: change.provenance,
    previousStart: previousStart,
    newStart: newStart,
    ticketStillValid: change.ticketStillValid ?? true,
    refund: refund == null || refund.isEmpty ? null : Refund(where: refund),
    severity: change.severity,
  );
}
