import 'dart:convert';
import 'dart:typed_data';

import 'package:http/http.dart' as http;

import 'auth_api.dart';

/// What `POST /tickets` answered (API Outline, "Connect to an event").
sealed class TicketUploadResult {
  const TicketUploadResult();
}

/// The ticket matched a registered event and the participant is connected to
/// it. The event's data is the organization's; gate, sector and seat are as
/// read from the ticket.
final class TicketConnected extends TicketUploadResult {
  const TicketConnected({
    required this.connectionId,
    required this.eventId,
    required this.eventName,
    required this.start,
    required this.venueName,
    this.ticketId,
    this.doorsOpen,
    this.gate,
    this.sector,
    this.seat,
  });

  final String connectionId;

  /// Null when the participant was connected to the event without a ticket.
  final String? ticketId;
  final String eventId;
  final String eventName;
  final DateTime start;
  final DateTime? doorsOpen;
  final String venueName;
  final String? gate;
  final String? sector;
  final String? seat;
}

/// The import waits for the event code printed on the ticket.
final class TicketNeedsEventCode extends TicketUploadResult {
  const TicketNeedsEventCode({
    required this.importId,
    this.gate,
    this.sector,
    this.seat,
  });

  final String importId;
  final String? gate;
  final String? sector;
  final String? seat;
}

/// The file has no readable QR code, so nothing was stored.
final class TicketWithoutQrCode extends TicketUploadResult {
  const TicketWithoutQrCode();
}

/// A refusal from Core, with its error code: `RATE_LIMITED` after too many
/// imports in an hour, `TICKET_ALREADY_IMPORTED` when another account has the
/// ticket, `EVENT_NOT_ON_CROWDED` when no registered event has the typed code,
/// `IMPORT_NOT_FOUND` when the pending import expired, `TICKET_NOT_FOUND` when
/// the ticket is not the participant's or is gone, `UNAUTHORIZED` when the
/// session ended, or `NETWORK` when Core could not be reached or did not
/// answer in time.
class TicketsApiException implements Exception {
  const TicketsApiException(this.code);

  final String code;

  bool get tooManyRequests => code == 'RATE_LIMITED';

  bool get alreadyImported => code == 'TICKET_ALREADY_IMPORTED';

  bool get eventNotOnCrowded => code == 'EVENT_NOT_ON_CROWDED';

  bool get importNotFound => code == 'IMPORT_NOT_FOUND';

  bool get ticketGone => code == 'TICKET_NOT_FOUND';

  /// The file is over the 10 MB Core takes.
  bool get fileTooLarge => code == 'HTTP_413';

  @override
  String toString() => 'TicketsApiException($code)';
}

/// Ticket import in Core (`POST /tickets` and
/// `POST /ticket-imports/{importId}/event-code`).
abstract interface class TicketsApi {
  /// Uploads a ticket PDF, or a screenshot or photo of it (PNG or JPEG), for
  /// the signed-in participant. Core tells them apart by the file's bytes.
  Future<TicketUploadResult> upload(Uint8List bytes, String fileName);

  /// Completes the pending import [importId] with the event code printed on
  /// the ticket. Core decides the event from the code.
  ///
  /// Throws [TicketsApiException] when no registered event has the code (the
  /// import is deleted), when the import expired, or when another account has
  /// the ticket.
  Future<TicketConnected> submitEventCode(String importId, String eventCode);

  /// The entry code of the ticket [ticketId], the text of its QR code
  /// (`GET /tickets/{ticketId}/entry-code`). Core gives it only to the owner.
  ///
  /// Throws [TicketsApiException] with `TICKET_NOT_FOUND` when the ticket is
  /// not the participant's or is gone, and with `NETWORK` without a network.
  Future<String> entryCode(String ticketId);
}

/// [TicketsApi] over HTTP, with the session's client ([AuthApi.client]), so
/// Core decides whose ticket it is.
class HttpTicketsApi implements TicketsApi {
  HttpTicketsApi({http.Client? client, String baseUrl = apiBaseUrl})
    : _client = client ?? http.Client(),
      _base = Uri.base.resolve(baseUrl.endsWith('/') ? baseUrl : '$baseUrl/');

  final http.Client _client;
  final Uri _base;

  @override
  Future<TicketUploadResult> upload(Uint8List bytes, String fileName) async {
    final request = http.MultipartRequest('POST', _base.resolve('tickets'))
      ..files.add(
        http.MultipartFile.fromBytes('file', bytes, filename: fileName),
      );
    final http.Response response;
    try {
      response = await http.Response.fromStream(await _client.send(request));
    } on Exception {
      throw const TicketsApiException('NETWORK');
    }
    return _result(response);
  }

  @override
  Future<TicketConnected> submitEventCode(
    String importId,
    String eventCode,
  ) async {
    final http.Response response;
    try {
      response = await _client.post(
        _base.resolve('ticket-imports/$importId/event-code'),
        headers: {'Content-Type': 'application/json'},
        body: jsonEncode({'eventCode': eventCode}),
      );
    } on Exception {
      throw const TicketsApiException('NETWORK');
    }
    final result = _result(response);
    if (result is TicketConnected) return result;
    throw TicketsApiException('HTTP_${response.statusCode}');
  }

  @override
  Future<String> entryCode(String ticketId) async {
    final http.Response response;
    try {
      response = await _client
          .get(
            _base.resolve(
              'tickets/${Uri.encodeComponent(ticketId)}/entry-code',
            ),
          )
          .timeout(const Duration(seconds: 15));
    } on Exception {
      throw const TicketsApiException('NETWORK');
    }
    if (response.statusCode == 401) {
      throw const TicketsApiException('UNAUTHORIZED');
    }
    final body = _json(response);
    final value = body['value'];
    if (response.statusCode == 200 &&
        body['format'] == 'QR' &&
        value is String &&
        value.isNotEmpty) {
      return value;
    }
    final code = body['code'];
    throw TicketsApiException(
      code is String ? code : 'HTTP_${response.statusCode}',
    );
  }

  static TicketUploadResult _result(http.Response response) {
    final body = _json(response);
    final ticket = body['ticket'] is Map<String, dynamic>
        ? body['ticket'] as Map<String, dynamic>
        : const <String, dynamic>{};
    final event = body['event'];
    final start = event is Map<String, dynamic>
        ? _instant(event['startDateTime'])
        : null;
    if (response.statusCode == 200 &&
        body['status'] == 'CONNECTED' &&
        body['connectionId'] is String &&
        event is Map<String, dynamic> &&
        event['id'] is String &&
        event['name'] is String &&
        start != null) {
      return TicketConnected(
        connectionId: body['connectionId'] as String,
        ticketId: _text(body['ticketId']),
        eventId: event['id'] as String,
        eventName: event['name'] as String,
        start: start,
        doorsOpen: _instant(event['doorsOpenAt']),
        venueName: _text(event['venueName']) ?? '',
        gate: _text(ticket['gate']),
        sector: _text(ticket['sector']),
        seat: _text(ticket['seat']),
      );
    }
    if (response.statusCode == 200 &&
        body['status'] == 'NEEDS_EVENT_CODE' &&
        body['importId'] is String) {
      return TicketNeedsEventCode(
        importId: body['importId'] as String,
        gate: _text(ticket['gate']),
        sector: _text(ticket['sector']),
        seat: _text(ticket['seat']),
      );
    }
    final code = body['code'];
    if (code == 'QR_CODE_NOT_FOUND') return const TicketWithoutQrCode();
    throw TicketsApiException(
      code is String ? code : 'HTTP_${response.statusCode}',
    );
  }

  /// A text field, or null when it is missing or not text, so an odd answer
  /// never fails with a type error.
  static String? _text(Object? value) => value is String ? value : null;

  static DateTime? _instant(Object? value) =>
      value is String ? DateTime.tryParse(value)?.toLocal() : null;

  static Map<String, dynamic> _json(http.Response response) {
    try {
      final decoded = jsonDecode(utf8.decode(response.bodyBytes));
      return decoded is Map<String, dynamic> ? decoded : const {};
    } on FormatException {
      return const {};
    }
  }
}
