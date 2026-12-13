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

/// The participant's reports in Core (API Outline, "Report and confirm").
abstract interface class ReportsApi {
  Future<ReportReceipt> submit(String eventId, ReportDraft draft);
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
