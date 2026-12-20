import 'dart:convert';

import 'package:http/http.dart' as http;
import 'package:http_parser/http_parser.dart';
import 'package:latlong2/latlong.dart';

import 'auth_api.dart';
import 'report_photo.dart';

/// A refusal from Core, with its error code (`NOT_AT_VENUE`,
/// `RATE_LIMITED`, `IMAGE_TOO_LARGE`), `NETWORK` when Core could not be
/// reached, or `HTTP_<status>` without a code.
class ReportsException implements Exception {
  const ReportsException(this.code);

  final String code;

  @override
  String toString() => 'ReportsException($code)';
}

/// What is sent to `POST /events/{eventId}/reports`.
class ReportDraft {
  const ReportDraft({
    required this.categoryCode,
    this.description,
    this.crowdLevel,
    this.queuePoint,
    this.waitMinutes,
    this.location,
    this.photo,
  });

  final String categoryCode;
  final String? description;

  /// `LOW`, `MODERATE`, `HIGH` or `FULL`.
  final String? crowdLevel;
  final String? queuePoint;
  final int? waitMinutes;

  /// Only the categories that need presence send it.
  final LatLng? location;
  final ReportPhoto? photo;

  Map<String, Object> toJson() => {
    'categoryCode': categoryCode,
    'description': ?description,
    'reportedCrowdLevel': ?crowdLevel,
    'reportedQueuePoint': ?queuePoint,
    'reportedWaitMinutes': ?waitMinutes,
    if (location case final location?)
      'location': {
        'latitude': location.latitude,
        'longitude': location.longitude,
      },
  };
}

/// Core's answer to an accepted report.
class ReportReceipt {
  const ReportReceipt({required this.id, required this.confirmationRequested});

  final String id;

  /// Whether other participants are asked to confirm it.
  final bool confirmationRequested;
}

/// Another participant's report that this participant was asked to confirm,
/// as `GET /reports/{reportId}/confirmation` gives it.
class ConfirmationPrompt {
  const ConfirmationPrompt({
    required this.reportId,
    required this.eventId,
    required this.eventName,
    required this.categoryCode,
    required this.reportedAt,
    this.crowdLevel,
    this.queuePoint,
    this.waitMinutes,
    this.answer,
  });

  final String reportId;
  final String eventId;
  final String eventName;
  final String categoryCode;
  final DateTime reportedAt;

  /// `LOW`, `MODERATE`, `HIGH` or `FULL`, for a crowd report.
  final String? crowdLevel;
  final String? queuePoint;
  final int? waitMinutes;

  /// `YES` or `NO` once answered.
  final String? answer;
}

/// The organization marked one of the participant's reports as helpful, as
/// `GET /me/contributions` gives it.
class CoreRecognition {
  const CoreRecognition({
    required this.id,
    required this.impact,
    required this.grantedAt,
    this.reachedUsers,
    this.resolvedAfterMinutes,
  });

  final String id;

  /// `INCIDENT_RESOLVED`, `ALERT_SENT` or `HELPFUL`.
  final String impact;
  final DateTime grantedAt;

  /// How many people the organization's alerts about it reached.
  final int? reachedUsers;

  /// How long after the report its incident was resolved.
  final int? resolvedAfterMinutes;
}

/// A report the participant sent, or their answer about someone else's, as
/// `GET /me/contributions` gives it. It never says who else took part.
class CoreContribution {
  const CoreContribution({
    required this.type,
    required this.id,
    required this.reportId,
    required this.eventId,
    required this.categoryCode,
    required this.at,
    required this.confirmedBy,
    required this.confirmed,
    this.eventName,
    this.description,
    this.answer,
    this.incidentStatus,
    this.recognition,
  });

  /// `REPORT` or `CONFIRMATION`.
  final String type;
  final String id;
  final String reportId;
  final String eventId;
  final String? eventName;
  final String categoryCode;

  /// Only for the participant's own report.
  final String? description;
  final DateTime at;

  /// `YES` or `NO`, for an answer.
  final String? answer;

  /// How many participants answered yes about the report.
  final int confirmedBy;
  final bool confirmed;

  /// `OPEN`, `ACKNOWLEDGED` or `RESOLVED` once it is in an incident.
  final String? incidentStatus;
  final CoreRecognition? recognition;
}

/// The participant's reports in Core (API Outline, "Report and confirm").
abstract interface class ReportsApi {
  Future<ReportReceipt> submit(String eventId, ReportDraft draft);

  /// The report [reportId] the participant was asked to confirm.
  Future<ConfirmationPrompt> confirmation(String reportId);

  /// Answers `YES` or `NO` about [reportId], from [location].
  Future<void> answer(String reportId, String answer, LatLng? location);

  /// Grants or withdraws the participant's location consent.
  Future<void> setLocationConsent(bool granted);

  /// The participant's own reports and answers, the newest first.
  Future<List<CoreContribution>> contributions();
}

/// [ReportsApi] over HTTP, with the session's client ([AuthApi.client]).
class HttpReportsApi implements ReportsApi {
  HttpReportsApi({http.Client? client, String baseUrl = apiBaseUrl})
    : _client = client ?? http.Client(),
      _base = Uri.base.resolve(baseUrl.endsWith('/') ? baseUrl : '$baseUrl/');

  final http.Client _client;
  final Uri _base;

  @override
  Future<ReportReceipt> submit(String eventId, ReportDraft draft) async {
    var response = await _post(eventId, draft);
    // The client refreshed an expired session but cannot resend a multipart
    // body itself.
    if (response.statusCode == 401) response = await _post(eventId, draft);
    Object? body;
    try {
      body = jsonDecode(utf8.decode(response.bodyBytes));
    } on FormatException {
      body = null;
    }
    if (response.statusCode == 201 &&
        body is Map<String, dynamic> &&
        body['reportId'] is String) {
      return ReportReceipt(
        id: body['reportId'] as String,
        confirmationRequested: body['confirmationRequested'] == true,
      );
    }
    final code = body is Map<String, dynamic> ? body['code'] : null;
    throw ReportsException(
      code is String ? code : 'HTTP_${response.statusCode}',
    );
  }

  @override
  Future<ConfirmationPrompt> confirmation(String reportId) async {
    final body = await _json(
      () => _client.get(_confirmationUri(reportId)),
      expected: 200,
    );
    return ConfirmationPrompt(
      reportId: body['reportId'] as String,
      eventId: body['eventId'] as String,
      eventName: body['eventName'] as String,
      categoryCode: body['categoryCode'] as String,
      reportedAt: DateTime.parse(body['reportedAt'] as String).toLocal(),
      crowdLevel: body['reportedCrowdLevel'] as String?,
      queuePoint: body['reportedQueuePoint'] as String?,
      waitMinutes: (body['reportedWaitMinutes'] as num?)?.toInt(),
      answer: body['answer'] as String?,
    );
  }

  @override
  Future<void> answer(String reportId, String answer, LatLng? location) =>
      _json(
        () => _client.put(
          _confirmationUri(reportId),
          headers: const {'Content-Type': 'application/json'},
          body: jsonEncode({
            'answer': answer,
            if (location != null)
              'location': {
                'latitude': location.latitude,
                'longitude': location.longitude,
              },
          }),
        ),
        expected: 204,
      );

  @override
  Future<void> setLocationConsent(bool granted) => _json(
    () => _client.put(
      _base.resolve('me/location-consent'),
      headers: const {'Content-Type': 'application/json'},
      body: jsonEncode({'granted': granted}),
    ),
    expected: 200,
  );

  @override
  Future<List<CoreContribution>> contributions() async {
    final http.Response response;
    try {
      response = await _client.get(_base.resolve('me/contributions'));
    } on Exception {
      throw const ReportsException('NETWORK');
    }
    final Object? body;
    try {
      body = jsonDecode(utf8.decode(response.bodyBytes));
    } on FormatException {
      throw ReportsException('HTTP_${response.statusCode}');
    }
    if (response.statusCode != 200 || body is! List) {
      final code = body is Map<String, dynamic> ? body['code'] : null;
      throw ReportsException(
        code is String ? code : 'HTTP_${response.statusCode}',
      );
    }
    return [
      for (final item in body.cast<Map<String, dynamic>>())
        CoreContribution(
          type: item['type'] as String,
          id: item['id'] as String,
          reportId: item['reportId'] as String,
          eventId: item['eventId'] as String,
          eventName: item['eventName'] as String?,
          categoryCode: item['categoryCode'] as String,
          description: item['description'] as String?,
          at: DateTime.parse(item['at'] as String).toLocal(),
          answer: item['answer'] as String?,
          confirmedBy: (item['confirmedBy'] as num?)?.toInt() ?? 0,
          confirmed: item['confirmed'] == true,
          incidentStatus: item['incidentStatus'] as String?,
          recognition: switch (item['recognition']) {
            final Map<String, dynamic> r => CoreRecognition(
              id: r['id'] as String,
              impact: r['impact'] as String,
              grantedAt: DateTime.parse(r['grantedAt'] as String).toLocal(),
              reachedUsers: (r['reachedUsers'] as num?)?.toInt(),
              resolvedAfterMinutes: (r['resolvedAfterMinutes'] as num?)
                  ?.toInt(),
            ),
            _ => null,
          },
        ),
    ];
  }

  Uri _confirmationUri(String reportId) =>
      _base.resolve('reports/${Uri.encodeComponent(reportId)}/confirmation');

  /// The JSON object Core answered with [expected]; empty without a body.
  Future<Map<String, dynamic>> _json(
    Future<http.Response> Function() send, {
    required int expected,
  }) async {
    final http.Response response;
    try {
      response = await send();
    } on Exception {
      throw const ReportsException('NETWORK');
    }
    Object? body;
    try {
      body = response.body.isEmpty
          ? null
          : jsonDecode(utf8.decode(response.bodyBytes));
    } on FormatException {
      body = null;
    }
    if (response.statusCode == expected) {
      return body is Map<String, dynamic> ? body : const {};
    }
    final code = body is Map<String, dynamic> ? body['code'] : null;
    throw ReportsException(
      code is String ? code : 'HTTP_${response.statusCode}',
    );
  }

  Future<http.Response> _post(String eventId, ReportDraft draft) async {
    final request =
        http.MultipartRequest(
            'POST',
            _base.resolve('events/${Uri.encodeComponent(eventId)}/reports'),
          )
          ..files.add(
            http.MultipartFile.fromString(
              'report',
              jsonEncode(draft.toJson()),
              contentType: MediaType('application', 'json'),
            ),
          );
    if (draft.photo case final photo?) {
      request.files.add(
        http.MultipartFile.fromBytes(
          'photo',
          photo.bytes,
          filename: photo.name.isEmpty ? 'foto' : photo.name,
        ),
      );
    }
    try {
      return await http.Response.fromStream(await _client.send(request));
    } on Exception {
      throw const ReportsException('NETWORK');
    }
  }
}
