import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_map/flutter_map.dart' show TileProvider;
import 'package:http/http.dart' as http;
import 'package:latlong2/latlong.dart';
import 'package:url_launcher/url_launcher.dart';

import '../ui/ui.dart';
import '../utils/pt_format.dart';

import 'auth_api.dart';
import 'connections_api.dart';
import 'demo_data.dart';
import 'device_location.dart';
import 'events_api.dart';
import 'password_strength.dart';
import 'models.dart';
import 'notification_settings_api.dart';
import 'notifications_api.dart';
import 'offline_cache.dart';
import 'push_api.dart';
import 'routing_api.dart';
import 'report_photo.dart';
import 'reports_api.dart';
import 'tickets_api.dart';
import 'transport_api.dart';

/// How the last load of the participant's events (P1) from Core went.
enum ConnectionsStatus { idle, loading, loaded, failed }

/// App state for the participant screens. Registration, sign-in and the
/// pages of events Core knows go to Core, and the notifications to
/// Notifications; the wallet and the rest are [DemoData] until their APIs
/// are wired in. Screens read it with `AppStore.of(context)` and rebuild
/// when it changes.
class AppStore extends ChangeNotifier {
  AppStore({
    DateTime Function()? clock,
    AuthApi? auth,
    NotificationsApi? notifications,
    EventsApi? events,
    this._session,
    this.ticketsApi,
    this.connectionsApi,
    this.settingsApi,
    this.push,
    this.pushDevicesApi,
    this.offlineCache,
    TransportApi? transport,
    RoutingApi? routing,
    this.deviceLocation = const GeolocatorLocation(),
    this.mapTiles,
    Future<bool> Function(Uri url)? openUrl,
    this.reportsApi,
    this.photoPicker = const DevicePhotoPicker(),
  }) : _clock = clock ?? DateTime.now,
       _auth = auth ?? HttpAuthApi() {
    // Core's APIs send the session's token or cookies, and refresh it.
    _notificationsApi =
        notifications ?? HttpNotificationsApi(client: _auth.client);
    _eventsApi = events ?? HttpEventsApi(client: _auth.client);
    // The map, route and transport providers are not Crowded's: they get a
    // plain client, never the session's token.
    final providers = http.Client();
    transportApi = transport ?? HttpTransportApi(client: providers);
    routingApi = routing ?? HttpRoutingApi(client: providers);
    this.openUrl = openUrl ?? ((url) => launchUrl(url));
    _auth.onEnded = _sessionEnded;
    final demo = DemoData(now);
    _registered = {for (final e in demo.registered) e.id: e};
    // With Core's connections, its list is the participant's events.
    _tickets = connectionsApi == null ? demo.tickets : [];
    _public = connectionsApi == null ? demo.publicIds : {};
    _left = demo.leftEvents;
    for (final survey in demo.surveys) {
      (_surveys[survey.eventId] ??= []).add(survey);
    }
    _settings = connectionsApi == null
        ? NotificationSettings(
            perEvent: {
              demo.jazzNoParque.id: {
                for (final kind in NotificationKind.values)
                  kind: kind == NotificationKind.officialChange,
              },
            },
          )
        : NotificationSettings();
    _confirmations = demo.confirmationRequests;
    _recognitions = demo.recognitions;
    _contributions = demo.contributions;
    if (_session != null) _startNotifications();
  }

  final DateTime Function() _clock;
  final AuthApi _auth;

  /// Core's ticket import. Without it, ticket import uses demo data; it is
  /// set once the screens use the real sign-in.
  final TicketsApi? ticketsApi;

  /// Core's connections. Without it, access codes use demo data; it is set
  /// once the screens use the real sign-in.
  final ConnectionsApi? connectionsApi;

  /// Notifications' settings. Without it, the settings stay on this device.
  final NotificationSettingsApi? settingsApi;

  /// The phone's push service; null in a browser or a build without
  /// Firebase, where notifications only reach the notification center.
  final PushMessaging? push;

  /// Registers the phone for push in Notifications; push needs both.
  final PushDevicesApi? pushDevicesApi;

  /// The device's copy of the participant's events, so they show without
  /// network. Without it, nothing is kept.
  final OfflineCache? offlineCache;

  // How to get to the venue (P18): the operator's data, the route and the
  // map's tiles come straight from their providers.

  late final TransportApi transportApi;
  late final RoutingApi routingApi;

  /// The device's position, asked only after the participant agreed.
  final DeviceLocation deviceLocation;

  /// Where the map's tiles come from; null for OpenStreetMap's.
  final TileProvider? mapTiles;

  /// Opens a page outside the app ("Abrir no mapa").
  late final Future<bool> Function(Uri url) openUrl;

  final Map<String, NearbyTransport> _transport = {};

  /// What the operator last reported near [eventId]'s venue; kept for the
  /// session so a later failure can still show it with its time.
  NearbyTransport? lastTransport(String eventId) => _transport[eventId];

  /// Asks the operator for the arrivals near [venue] and keeps a valid
  /// answer. Fails with a [TransportException].
  Future<NearbyTransport> loadTransport(String eventId, LatLng venue) async {
    final found = await transportApi.near(venue);
    _transport[eventId] = found;
    return found;
  }

  /// Core's reports. Without it, reports stay on this device (demo data).
  final ReportsApi? reportsApi;

  /// The camera and gallery a report's photo comes from.
  final PhotoPicker photoPicker;

  late final Map<String, Event> _registered;
  late List<Ticket> _tickets;
  late Set<String> _public;
  late Map<String, DateTime> _left;
  late NotificationSettings _settings;
  late List<ConfirmationRequest> _confirmations;
  late List<Recognition> _recognitions;

  /// The organization's requests by event, newest first (P17).
  final Map<String, List<Survey>> _surveys = {};
  late List<Contribution> _contributions;

  /// The signed-in participant, as the entry code's holder (P19).
  String get userName => _session?.email ?? '';

  DateTime get now => _clock();

  static AppStore of(BuildContext context) =>
      context.dependOnInheritedWidgetOfExactType<AppStoreScope>()!.notifier!;

  /// The store, or null outside the app, such as in the component gallery.
  static AppStore? maybeOf(BuildContext context) =>
      context.dependOnInheritedWidgetOfExactType<AppStoreScope>()?.notifier;

  /// The event's image as a picture to draw, when it has one and it loaded.
  static ImageProvider? imageOf(BuildContext context, Event event) {
    final bytes = maybeOf(context)?.eventImage(event);
    return bytes == null ? null : MemoryImage(bytes);
  }

  // Account (C0, C1, C3): registration and sign-in in Core. The session
  // outlives a reload: cookies on the web, secure storage on a phone
  // (ADR 0021).

  AuthSession? _session;
  AuthSession? get session => _session;
  Account? get account =>
      _session == null ? null : Account(email: _session!.email);
  bool get signedIn => _session != null;

  static const minPasswordLength = 8;

  /// Signs in. Returns an error message, or null when signed in.
  Future<String?> signIn({
    required String email,
    required String password,
  }) async {
    if (!_looksLikeEmail(email)) return 'Introduz um email válido.';
    if (password.isEmpty) return 'Introduz a palavra-passe.';
    try {
      final session = await _auth.signIn(
        email: email.trim(),
        password: password,
      );
      if (session.role != 'PARTICIPANT') {
        // Core started a session for the organization's account: end it.
        unawaited(_auth.signOut());
        return _organizationAccount;
      }
      _organizationSession = false;
      _session = session;
      _startNotifications();
      unawaited(_showSavedEvents(session));
      unawaited(_readLocationConsent());
      notifyListeners();
      return null;
    } on AuthException catch (e) {
      return _authError(e.code);
    }
  }

  /// Creates a participant account and signs in with it. [confirmation] is
  /// the password typed again, so a typo does not lock the participant out.
  /// Returns an error message, or null when signed in.
  Future<String?> register({
    required String email,
    required String password,
    required String confirmation,
  }) async {
    if (!_looksLikeEmail(email)) return 'Introduz um email válido.';
    if (password.length < minPasswordLength) {
      return 'Usa pelo menos $minPasswordLength caracteres na palavra-passe.';
    }
    if (!PasswordStrength.of(password).meetsTheRule) {
      return _weakPassword;
    }
    if (confirmation != password) return 'As palavras-passe não coincidem.';
    try {
      await _auth.register(email: email.trim(), password: password);
    } on AuthException catch (e) {
      return _authError(e.code);
    }
    return signIn(email: email, password: password);
  }

  static const _weakPassword =
      'A palavra-passe não cumpre os requisitos de segurança: deve incluir '
      'uma letra maiúscula, uma letra minúscula, um algarismo e um símbolo.';

  /// The participant's message for a refusal from Core.
  static String _authError(String code) => switch (code) {
    'INVALID_CREDENTIALS' => 'O email ou a palavra-passe estão errados.',
    'EMAIL_ALREADY_REGISTERED' =>
      'Já existe uma conta com este email. Entra com ela.',
    'PASSWORD_TOO_SHORT' =>
      'Usa pelo menos $minPasswordLength caracteres na palavra-passe.',
    'PASSWORD_TOO_LONG' => 'Usa uma palavra-passe mais curta.',
    'PASSWORD_TOO_WEAK' => _weakPassword,
    'RATE_LIMITED' =>
      'Demasiadas tentativas. Tenta novamente daqui a alguns minutos.',
    'PASSWORD_CHANGE_REQUIRED' => _organizationAccount,
    'NETWORK' => 'Não foi possível ligar ao Crowded. Verifica a ligação e tenta novamente.',
    _ => 'Não foi possível entrar agora. Tenta novamente.',
  };

  static const _organizationAccount =
      'Esta conta é de uma organização. Entra no backoffice.';

  bool _restoring = false;

  /// Whether the session of an earlier visit is being picked up, so no page
  /// asks to sign in meanwhile.
  bool get restoring => _restoring;

  bool _organizationSession = false;

  /// What the sign-in page says when the browser's session belongs to an
  /// organization's account, which signed in to the backoffice.
  String? get organizationNotice =>
      _organizationSession ? _organizationAccount : null;

  /// The location consent kept in Core, which the sign-in answer does not
  /// carry, so a participant who gave it is not asked again (P10).
  Future<void> _readLocationConsent() async {
    final AuthSession? me;
    try {
      me = await _auth.restore();
    } on Exception {
      return;
    }
    if (me?.locationConsentGranted == true && _session != null) {
      locationAllowed = true;
      notifyListeners();
    }
  }

  /// Picks up the session of an earlier visit, from Core's cookies on the
  /// web or the phone's secure storage.
  Future<void> restoreSession() async {
    _restoring = true;
    notifyListeners();
    final AuthSession? session;
    try {
      session = await _auth.restore();
    } finally {
      _restoring = false;
    }
    if (session != null && session.role == 'PARTICIPANT') {
      _session = session;
      if (session.locationConsentGranted == true) locationAllowed = true;
      _startNotifications();
      unawaited(_showSavedEvents(session));
    } else {
      _organizationSession = session != null;
      // The browser now belongs to an organization's account, not to the
      // participant whose events the device kept.
      if (session != null) unawaited(offlineCache?.clear());
    }
    notifyListeners();
  }

  /// Signs out with Core and deletes what the app kept of Core's events.
  /// The phone stops receiving pushes first, while the session can still
  /// remove its registration.
  void signOut() {
    final deviceId = _pushDeviceId;
    unawaited(_leavePush(deviceId).whenComplete(_auth.signOut));
    _organizationSession = false;
    _signedOut();
  }

  /// Core ended the session, such as after 30 days without use. The
  /// registration cannot be removed without a session: forgetting the token
  /// makes Notifications remove it at the next push.
  void _sessionEnded() {
    if (_session == null) {
      // Found when the app starts: the device may still keep the last
      // participant's events.
      unawaited(offlineCache?.clear());
      return;
    }
    unawaited(_leavePush(null));
    _signedOut();
  }

  void _signedOut() {
    _stopNotifications();
    _forgetCoreEvents();
    _session = null;
    notifyListeners();
  }

  /// Deletes the account and its personal data in Core (C3), confirmed with
  /// its [password], and then everything the device kept. Reports and answers
  /// stay, without a link to the account. Returns an error message, or null
  /// when deleted.
  Future<String?> deleteAccount({required String password}) async {
    try {
      await _auth.deleteAccount(password: password);
    } on AuthException catch (e) {
      return switch (e.code) {
        'WRONG_PASSWORD' => 'A palavra-passe está errada.',
        'RATE_LIMITED' || 'NETWORK' => _authError(e.code),
        _ => 'Não foi possível apagar a conta agora. Tenta novamente.',
      };
    }
    _tickets = [];
    _public = {};
    _left = {};
    _stopNotifications();
    _forgetCoreEvents();
    _surveys.clear();
    _confirmations = [];
    _recognitions = [];
    _contributions = [];
    _settings = NotificationSettings();
    pendingImport = null;
    // Notifications deletes the account's devices with it.
    unawaited(_leavePush(null));
    // The next account on this device gives its own consent.
    locationAllowed = false;
    _organizationSession = false;
    _session = null;
    notifyListeners();
    return null;
  }

  static bool _looksLikeEmail(String value) =>
      RegExp(r'^[^@\s]+@[^@\s]+\.[^@\s]+$').hasMatch(value.trim());

  // Notification settings (C2, and per event from P5).

  NotificationSettings get notificationSettings => _settings;

  /// By event id, the connection that per-event settings name in
  /// Notifications.
  final Map<String, String> _connectionIds = {};

  /// Loads the settings from Notifications. Without [settingsApi] or a
  /// session, or when it fails, the settings shown stay.
  Future<void> refreshNotificationSettings() async {
    final api = settingsApi;
    final session = _session;
    if (api == null || session == null) return;
    try {
      final loaded = await api.read();
      if (_session != session) return;
      _settings = loaded;
      notifyListeners();
    } on NotificationsException {
      // Shown again from the next load.
    }
  }

  /// Turns [kind] on or off for every event or, with [eventId], for that
  /// event only. Shows the change at once and undoes it when Notifications
  /// refuses it. Returns an error message, or null when saved.
  Future<String?> changeNotificationSetting(
    NotificationKind kind, {
    required bool enabled,
    String? eventId,
  }) async {
    final choices = eventId == null
        ? _settings.overall
        : (_settings.perEvent[eventId] ??= {});
    final had = choices.containsKey(kind);
    final before = choices[kind];
    choices[kind] = enabled;
    notifyListeners();
    final api = settingsApi;
    if (api == null || _session == null) return null;
    final connectionId = eventId == null ? null : _connectionIds[eventId];
    try {
      if (eventId != null && connectionId == null) {
        // Not yet in the participant's list from Core.
        throw const NotificationsException('CONNECTION_NOT_FOUND');
      }
      await api.change(kind, enabled: enabled, connectionId: connectionId);
      return null;
    } on NotificationsException {
      if (choices[kind] == enabled) {
        if (had) {
          choices[kind] = before!;
        } else {
          choices.remove(kind);
        }
        notifyListeners();
      }
      return 'Não foi possível guardar a alteração. Tenta de novo.';
    }
  }

  /// Events with a ticket or joined with an access code, soonest first.
  List<Event> get connectedEvents =>
      [for (final t in _tickets) t.event, ...publicEvents]
        ..sort((a, b) => a.start.compareTo(b.start));

  /// Core answers an event's page only to a connected participant.
  bool isConnected(String eventId) =>
      ticketFor(eventId) != null ||
      _public.contains(eventId) ||
      _fromCore.containsKey(eventId);

  /// Connected events taking place today, the one in progress (or starting
  /// next) first: the events a participant can report about (P11).
  List<Event> get eventsToday {
    final today = connectedEvents.where((e) => e.isToday(now));
    bool inProgress(Event e) =>
        !e.start.isAfter(now) && (e.end == null || e.end!.isAfter(now));
    return [...today.where(inProgress), ...today.where((e) => !inProgress(e))];
  }

  /// For callbacks: reads the store without rebuilding on changes.
  static AppStore read(BuildContext context) =>
      context.getInheritedWidgetOfExactType<AppStoreScope>()!.notifier!;

  // Connectivity (demo toggle until real connectivity checks exist).

  DateTime? _offlineSince;
  bool get offline => _offlineSince != null;

  /// When the data on screen was last saved, while offline.
  DateTime? get savedAt => _offlineSince;

  void setOffline(bool value) {
    _offlineSince = value ? now : null;
    notifyListeners();
  }

  // Location (P10). Consent is asked once and kept in Core, which asks only
  // participants who gave it to confirm reports; the approximate position is
  // read once per report or answer and forgotten after it. Core's events
  // check the device's position; demo events use a toggle.

  bool locationAllowed = false;

  void allowLocation() {
    locationAllowed = true;
    final api = reportsApi;
    // Best effort: without it Core only asks this participant to confirm
    // nothing, and the next consent tries again.
    if (api != null && signedIn) {
      unawaited(api.setLocationConsent(true).catchError((Object _) {}));
    }
    notifyListeners();
  }

  /// Gives or withdraws the location consent from the account (Conta ·
  /// Localização), kept in Core first so a withdrawal is never only local.
  ///
  /// Throws [ReportsException] when Core cannot store it.
  Future<void> changeLocationConsent(bool granted) async {
    final api = reportsApi;
    if (api != null && signedIn) await api.setLocationConsent(granted);
    locationAllowed = granted;
    notifyListeners();
  }

  /// The participant agreed, this session, to share their approximate
  /// position for the way to a venue. A consent of its own: the position then
  /// goes to the routing provider, which the presence check never uses.
  bool directionsLocationAllowed = false;

  void allowDirectionsLocation() {
    directionsLocationAllowed = true;
    notifyListeners();
  }

  bool _awayFromVenue = false;
  bool get awayFromVenue => _awayFromVenue;

  void setAwayFromVenue(bool value) {
    _awayFromVenue = value;
    notifyListeners();
  }

  /// The position read for the report or answer in progress, never saved.
  LatLng? _position;

  /// Whether [event]'s reports go to Core.
  bool sendsToCore(Event event) =>
      reportsApi != null && _coreId.hasMatch(event.id);

  /// Reads the device's approximate position, for the checks of a report or
  /// an answer.
  Future<void> locate() async {
    _position = await deviceLocation.approximate();
    notifyListeners();
  }

  /// Whether the device's position is unknown, for an event that needs it.
  bool locationUnknown(Event event) => sendsToCore(event) && _position == null;

  /// Within the event's radius of the venue, as required to report (P12).
  /// Core checks it again with the position sent.
  bool isNearVenue(Event event) {
    if (!sendsToCore(event)) return !_awayFromVenue;
    final here = _position;
    final venue = event.location;
    return here != null &&
        venue != null &&
        const Distance().distance(venue, here) <= event.reportRadiusMeters;
  }

  // Events and tickets.

  /// A registered event, as Core last sent it when it knows it. Pages of
  /// events the participant is not connected to are not shown: use
  /// [isConnected].
  Event? eventById(String id) =>
      _fromCore[id] ?? _connected[id] ?? _registered[id];

  // Events from Core (P5, P6, P7): each page loads the event and its history
  // when it opens, and follows its live stream while it is open (ADR 0007).
  // What loaded last stays on screen when a later load fails or the stream
  // drops, with the time it was loaded. Demo events, which Core does not
  // know, are not asked for.

  late final EventsApi _eventsApi;
  final Map<String, Event> _fromCore = {};

  // Event images from Core, by event and upload time, fetched once each.
  final Map<String, Uint8List> _images = {};
  final Set<String> _imagesLoading = {};

  /// The event's image, or null while it loads, when it has none or when it
  /// cannot be fetched (the card keeps its gradient). The first call starts
  /// the download; the store notifies its listeners once it arrives.
  Uint8List? eventImage(Event event) {
    final updatedAt = event.imageUpdatedAt;
    if (updatedAt == null) return null;
    final key = '${event.id}@${updatedAt.toIso8601String()}';
    final image = _images[key];
    if (image != null || !_imagesLoading.add(key)) return image;
    unawaited(
      _eventsApi.image(event.id).then(
        (bytes) {
          _images[key] = bytes;
          notifyListeners();
        },
        // A failed image is not retried until the event's image changes.
        onError: (Object _) {},
      ),
    );
    return null;
  }

  final Map<String, EventSync> _syncs = {};
  final Map<String, List<CoreChange>> _histories = {};
  final Map<String, _EventFollow> _follows = {};

  static final _coreId = RegExp(
    r'^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$',
    caseSensitive: false,
  );

  /// How the last load of [eventId] from Core went: loading until its first
  /// answer, and null for a demo event.
  EventSync? syncOf(String eventId) =>
      _syncs[eventId] ??
      (signedIn && _coreId.hasMatch(eventId)
          ? const EventSync(loading: true)
          : null);

  /// Whether [eventId]'s page shows saved data: the device is offline, or
  /// its last load from Core failed after an earlier one worked.
  bool showsSavedData(String eventId) =>
      offline || (_syncs[eventId]?.showsSavedData ?? false);

  /// When the data shown for [eventId] was saved, while [showsSavedData].
  DateTime? savedAtFor(String eventId) =>
      offline ? savedAt : _syncs[eventId]?.syncedAt;

  /// Loads [eventId]'s page, history and requests from Core, unless it is a
  /// demo event or a load is already on its way. Requests that fail to load
  /// keep the ones shown, without failing the page.
  Future<void> refreshEvent(String eventId) async {
    final session = _session;
    final previous = _syncs[eventId];
    if (session == null ||
        !_coreId.hasMatch(eventId) ||
        (previous?.loading ?? false)) {
      return;
    }
    // A retry keeps the last failure, so saved data stays labelled as saved.
    _syncs[eventId] = EventSync(
      syncedAt: previous?.syncedAt,
      loading: true,
      failure: previous?.failure,
    );
    notifyListeners();
    final surveys = _eventsApi
        .surveys(eventId)
        .then<List<Survey>?>((found) => found, onError: (Object _) => null);
    try {
      final page = await _eventsApi.page(eventId);
      final history = await _eventsApi.changes(eventId);
      final found = await surveys;
      if (!identical(_session, session)) return;
      _keep(eventId, page, history);
      if (found != null) _surveys[eventId] = found;
    } on EventsException catch (e) {
      if (!identical(_session, session)) return;
      _failed(eventId, e.code, noLongerVisible: e.noLongerVisible);
    }
    notifyListeners();
  }

  void _keep(String eventId, EventPage page, List<CoreChange> history) {
    _fromCore[eventId] = eventFromCore(page, history);
    _histories[eventId] = history;
    _syncs[eventId] = EventSync(syncedAt: now);
  }

  /// Records a failed load or a dropped stream; [loading] keeps a load on
  /// its way.
  void _failed(
    String eventId,
    String code, {
    required bool noLongerVisible,
    bool loading = false,
  }) {
    final previous = _syncs[eventId];
    if (code == 'NOT_CONNECTED') {
      // The participant left the event elsewhere: what the device saved of
      // it goes too.
      _forgetEvent(eventId);
      _left[eventId] ??= now;
    } else if (noLongerVisible) {
      _fromCore.remove(eventId);
      _histories.remove(eventId);
    }
    // An event only the list has shows what the list saved.
    final saved =
        previous?.syncedAt ??
        (_connected.containsKey(eventId) ? connectionsSyncedAt : null);
    _syncs[eventId] = EventSync(
      syncedAt: noLongerVisible ? null : saved,
      loading: loading,
      failure: code,
    );
  }

  /// Follows [eventId]'s live stream while a page shows it; each call needs
  /// an [unfollowEvent] when that page closes.
  void followEvent(String eventId) {
    final follow = _follows[eventId];
    if (follow != null) {
      follow.pages++;
      return;
    }
    if (!signedIn || !_coreId.hasMatch(eventId)) return;
    _follows[eventId] = _EventFollow();
    _connectEvent(eventId);
  }

  /// Stops following [eventId] once no page shows it.
  void unfollowEvent(String eventId) {
    final follow = _follows[eventId];
    if (follow == null || --follow.pages > 0) return;
    follow.close();
    _follows.remove(eventId);
  }

  void _connectEvent(String eventId) {
    final follow = _follows[eventId];
    final session = _session;
    if (follow == null || session == null) return;
    follow.retry = null;
    follow.stream = _eventsApi
        .live(eventId)
        .listen(
          (page) => _onEventPage(eventId, session, page),
          onError: (Object error) => _onEventStreamEnded(eventId, error),
          onDone: () => _onEventStreamEnded(eventId, null),
          cancelOnError: true,
        );
  }

  /// A page from the stream. It names only the latest change, so the
  /// history is loaded again when that is a new one.
  Future<void> _onEventPage(
    String eventId,
    AuthSession session,
    EventPage page,
  ) async {
    final follow = _follows[eventId];
    if (follow == null) return;
    follow.failures = 0;
    follow.latest = page;
    var history = _histories[eventId];
    if (history == null || history.firstOrNull?.id != page.latestChange?.id) {
      try {
        history = await _eventsApi.changes(eventId);
      } on EventsException catch (e) {
        if (!identical(_session, session)) return;
        _failed(eventId, e.code, noLongerVisible: e.noLongerVisible);
        notifyListeners();
        return;
      }
      if (!identical(_session, session)) return;
    }
    // A later page may have come while the history was loading.
    _keep(eventId, _follows[eventId]?.latest ?? page, history);
    notifyListeners();
  }

  void _onEventStreamEnded(String eventId, Object? error) {
    final follow = _follows[eventId];
    if (follow == null) return;
    follow.stream = null;
    if (!signedIn) return;
    final code = error is EventsException ? error.code : 'STREAM_ENDED';
    // A refused session ends the stream: signing in again opens the page anew.
    if (code == 'UNAUTHORIZED') return;
    final gone = error is EventsException && error.noLongerVisible;
    _failed(
      eventId,
      code,
      noLongerVisible: gone,
      loading: _syncs[eventId]?.loading ?? false,
    );
    notifyListeners();
    if (gone) return;
    follow.failures++;
    follow.retry = Timer(
      reconnectDelay(follow.failures),
      () => _connectEvent(eventId),
    );
  }

  void _forgetCoreEvents() {
    for (final follow in _follows.values) {
      follow.close();
    }
    _follows.clear();
    _fromCore.clear();
    _surveys.removeWhere((eventId, _) => _coreId.hasMatch(eventId));
    _transport.clear();
    directionsLocationAllowed = false;
    _connected.clear();
    _connectionIds.clear();
    _settings = NotificationSettings();
    _coreOrder = {};
    _connectionsAccount++;
    _connectionsLoad = null;
    _connectionsStale = false;
    _tickets.removeWhere((t) => _coreId.hasMatch(t.event.id));
    connectionsStatus = ConnectionsStatus.idle;
    connectionsSyncedAt = null;
    _connectionsUnreachable = false;
    _savedConnections = null;
    _entryCodes.clear();
    unawaited(offlineCache?.clear());
    _syncs.clear();
    _histories.clear();
    // Public events joined through Core belong to this account, not to the
    // next one signed in on the device.
    _public.removeWhere(_coreId.hasMatch);
  }

  /// Wallet order: soonest first.
  List<Ticket> get tickets =>
      [..._tickets]..sort((a, b) => a.event.start.compareTo(b.event.start));

  Ticket? ticketFor(String eventId) =>
      _tickets.where((t) => t.event.id == eventId).firstOrNull;

  int get changedTicketCount =>
      _tickets.where((t) => t.event.status != EventStatus.scheduled).length;

  /// Public events joined with an access code, soonest first ("Eventos
  /// públicos" in P1).
  List<Event> get publicEvents =>
      _public.map(eventById).whereType<Event>().toList()
        ..sort((a, b) => a.start.compareTo(b.start));

  // The participant's events from Core (P1): loaded when the screen opens
  // and on request. They replace the tickets and public events held until
  // then, and keep Core's order, the events that have not ended first.

  final Map<String, Event> _connected = {};
  Map<String, int> _coreOrder = {};

  /// The load running now, which a later request joins.
  Future<void>? _connectionsLoad;

  /// Whether something changed while a load was running, so it asks again.
  bool _connectionsStale = false;

  /// Changes when the account signs out, so an answer for the last one is
  /// dropped.
  int _connectionsAccount = 0;

  /// How the last load of [connections] from Core went; idle without
  /// [connectionsApi].
  ConnectionsStatus connectionsStatus = ConnectionsStatus.idle;

  /// When Core read the list now shown, null before the first load. After a
  /// restart it is when it read the list the device kept.
  DateTime? connectionsSyncedAt;

  bool _connectionsUnreachable = false;

  /// Core's last answer about the events, as the device keeps it.
  Map<String, dynamic>? _savedConnections;

  /// The entry code of each ticket, by connection id, as the device keeps
  /// them (phones only).
  final Map<String, String> _entryCodes = {};

  /// The entry code of [eventId]'s ticket that the app already has, from
  /// Core earlier or from the device's copy; null when it has none.
  String? savedEntryCode(String eventId) {
    final ticket = ticketFor(eventId);
    if (ticket == null) return null;
    // Without Core, the demo tickets show a stand-in made from their id.
    return ticketsApi == null ? ticket.id : _entryCodes[ticket.id];
  }

  /// Asks Core for the entry code of [eventId]'s ticket and keeps it, so the
  /// device shows it without network (phones only keep it on the device). When
  /// Core cannot be reached, the code kept earlier is the answer. A ticket
  /// Core no longer knows as the participant's is dropped from the list.
  Future<EntryCodeResult> loadEntryCode(String eventId) async {
    final ticket = ticketFor(eventId);
    if (ticket == null) {
      return const EntryCodeResult.problem(EntryCodeProblem.gone);
    }
    final api = ticketsApi;
    if (api == null) return EntryCodeResult.code(ticket.id);
    final account = _connectionsAccount;
    final kept = _entryCodes[ticket.id];
    try {
      final code = await api.entryCode(ticket.id);
      if (account == _connectionsAccount && ticketFor(eventId) != null) {
        _entryCodes[ticket.id] = code;
        _writeSaved();
      }
      return EntryCodeResult.code(code);
    } on TicketsApiException catch (e) {
      if (e.ticketGone) {
        _entryCodes.remove(ticket.id);
        unawaited(refreshConnections());
        return const EntryCodeResult.problem(EntryCodeProblem.gone);
      }
      // Only the signed-in owner may see the code, so an ended session shows
      // none, not even the kept one.
      if (e.code == 'UNAUTHORIZED') {
        return const EntryCodeResult.problem(EntryCodeProblem.sessionEnded);
      }
      if (kept != null) return EntryCodeResult.code(kept);
      return EntryCodeResult.problem(
        e.code == 'NETWORK'
            ? EntryCodeProblem.offline
            : EntryCodeProblem.failed,
      );
    }
  }

  /// Whether the events shown were saved earlier: the device is offline, or
  /// the last load failed because Core could not be reached. It stays while
  /// the list is asked for again.
  bool get connectionsOffline => offline || _connectionsUnreachable;

  /// When the events shown were saved, while [connectionsOffline].
  DateTime? get connectionsSavedAt => connectionsSyncedAt ?? savedAt;

  /// The participant's events for P1, in Core's order; those not in its list
  /// yet follow, soonest first.
  List<ConnectedEvent> get connections {
    final all = [
      for (final t in _tickets) ConnectedEvent(event: t.event, ticket: t),
      for (final e in publicEvents) ConnectedEvent(event: e),
    ];
    return all..sort((a, b) {
      final first = _coreOrder[a.event.id];
      final second = _coreOrder[b.event.id];
      if (first != null && second != null) return first.compareTo(second);
      if (first != null) return -1;
      if (second != null) return 1;
      return a.event.start.compareTo(b.event.start);
    });
  }

  /// Loads the participant's events from Core. Without [connectionsApi] the
  /// demo events stay. A failed load keeps what was shown before. A request
  /// made while a load runs waits for it, and the load then asks once more.
  Future<void> refreshConnections() {
    final api = connectionsApi;
    if (api == null) return Future.value();
    final running = _connectionsLoad;
    if (running != null) {
      _connectionsStale = true;
      return running;
    }
    return _connectionsLoad = _loadConnections(api);
  }

  Future<void> _loadConnections(ConnectionsApi api) async {
    final account = _connectionsAccount;
    connectionsStatus = ConnectionsStatus.loading;
    notifyListeners();
    try {
      do {
        _connectionsStale = false;
        final list = await api.myConnections();
        if (account != _connectionsAccount) return;
        _showConnections(list);
        _saveConnections(list);
      } while (_connectionsStale);
      connectionsStatus = ConnectionsStatus.loaded;
      _connectionsUnreachable = false;
    } on ConnectionsApiException catch (e) {
      if (account == _connectionsAccount) {
        connectionsStatus = ConnectionsStatus.failed;
        _connectionsUnreachable = e.code == 'NETWORK';
      }
    } finally {
      if (account == _connectionsAccount) _connectionsLoad = null;
      notifyListeners();
    }
  }

  /// Shows what the device kept of the participant's events until Core
  /// answers, unless that already did.
  Future<void> _showSavedEvents(AuthSession session) async {
    final cache = offlineCache;
    if (cache == null || connectionsApi == null) return;
    final saved = await cache.read(session.userId);
    if (saved == null ||
        !identical(_session, session) ||
        connectionsSyncedAt != null) {
      return;
    }
    final list = myConnectionsFromJson(saved.connections);
    if (list == null) return;
    _entryCodes
      ..clear()
      ..addAll(saved.entryCodes);
    _showConnections(list);
    _savedConnections = saved.connections;
    notifyListeners();
  }

  /// Keeps Core's list on the device, with the entry codes of the tickets
  /// still in it.
  void _saveConnections(MyConnections list) {
    final json = list.json;
    if (json == null) return;
    _savedConnections = json;
    _entryCodes.removeWhere(
      (id, _) => !list.events.any((e) => e.connectionId == id),
    );
    _writeSaved();
  }

  void _writeSaved() {
    final cache = offlineCache;
    final session = _session;
    final saved = _savedConnections;
    if (cache == null || session == null || saved == null) return;
    unawaited(
      cache.write(
        OfflineSnapshot(
          userId: session.userId,
          connections: saved,
          entryCodes: Map.of(_entryCodes),
        ),
      ),
    );
  }

  /// Deletes [eventId] from what the device kept.
  void _dropSaved(String eventId, String? connectionId) {
    if (connectionId != null) _entryCodes.remove(connectionId);
    final saved = _savedConnections;
    final list = saved?['connections'];
    if (saved == null || list is! List) return;
    _savedConnections = {
      ...saved,
      'connections': [
        for (final item in list)
          if (!(item is Map<String, dynamic> &&
              item['event'] is Map<String, dynamic> &&
              (item['event'] as Map<String, dynamic>)['id'] == eventId))
            item,
      ],
    };
    _writeSaved();
  }

  void _showConnections(MyConnections list) {
    _tickets = [
      for (final e in list.events)
        if (e.ticket != null) e.ticket!,
    ];
    _public = {
      for (final e in list.events)
        if (e.ticket == null) e.event.id,
    };
    _connected
      ..clear()
      ..addAll({for (final e in list.events) e.event.id: e.event});
    _connectionIds
      ..clear()
      ..addAll({
        for (final e in list.events)
          if (e.connectionId != null) e.event.id: e.connectionId!,
      });
    _coreOrder = {
      for (final (index, e) in list.events.indexed) e.event.id: index,
    };
    for (final e in list.events) {
      _left.remove(e.event.id);
    }
    connectionsSyncedAt = list.syncedAt;
  }

  /// When the participant left [eventId], if they did (P8).
  DateTime? leftAt(String eventId) => _left[eventId];

  /// Connects to a public event with its access code, typed or read from
  /// its QR code (P21). With [connectionsApi], Core decides the event from
  /// the code. Returns the event's id, or null when no public event has that
  /// code.
  ///
  /// Throws [ConnectionsApiException] when Core refuses it for another
  /// reason or cannot be reached.
  Future<String?> joinWithAccessCode(String code) async {
    final String eventId;
    String? joinedConnectionId;
    final api = connectionsApi;
    if (api == null) {
      final normalized = code.trim().toUpperCase();
      final event = _registered.values
          .where((e) => e.accessCode == normalized)
          .firstOrNull;
      if (event == null) return null;
      eventId = event.id;
    } else {
      try {
        final joined = await api.joinWithAccessCode(code.trim());
        eventId = joined.eventId;
        joinedConnectionId = joined.connectionId;
      } on ConnectionsApiException catch (e) {
        if (e.notFound) return null;
        rethrow;
      }
    }
    _public.add(eventId);
    _left.remove(eventId);
    if (joinedConnectionId != null) {
      _connectionIds[eventId] = joinedConnectionId;
    }
    notifyListeners();
    // Core's list has the event's change and alerts, which the code did not give.
    if (api != null) unawaited(refreshConnections());
    return eventId;
  }

  static const _removeFailed =
      'Não foi possível remover o evento. Verifica a ligação e tenta de novo.';
  static const _removeSessionEnded = 'A tua sessão terminou. Entra outra vez.';

  /// Removes a ticket or leaves a public event. With [connectionsApi], Core
  /// ends the connection first, so its page, notifications and live stream
  /// are refused from then on; a connection Core no longer has counts as
  /// removed. The event's page and history saved on the device are deleted
  /// and its page is no longer shown.
  ///
  /// Returns an error message, or null when it was removed. On an error the
  /// event stays as it was.
  Future<String?> leaveEvent(String eventId) async {
    final error = await _removeInCore(eventId);
    if (error != null) return error;
    _forgetEvent(eventId);
    _syncs[eventId] = const EventSync(failure: 'NOT_CONNECTED');
    _left[eventId] = now;
    notifyListeners();
    // A list that Core read before the removal must not bring the event back.
    if (connectionsApi != null) unawaited(refreshConnections());
    return null;
  }

  Future<String?> _removeInCore(String eventId) async {
    final api = connectionsApi;
    if (api == null) return null;
    var connectionId = _connectionIds[eventId];
    if (connectionId == null) {
      // A demo event has no connection in Core.
      if (!_coreId.hasMatch(eventId)) return null;
      // Only Core's list gives the connection's id: without it the access
      // would not end in Core.
      await refreshConnections();
      if (connectionsStatus != ConnectionsStatus.loaded) return _removeFailed;
      connectionId = _connectionIds[eventId];
      // Core's list no longer has the event: it was removed already.
      if (connectionId == null) return null;
    }
    try {
      await api.remove(connectionId);
    } on ConnectionsApiException catch (e) {
      if (e.sessionEnded) return _removeSessionEnded;
      if (!e.connectionGone) return _removeFailed;
    }
    return null;
  }

  /// Deletes what the device saved of [eventId]: its page, history, change
  /// and notification choices, and its place among the participant's events.
  void _forgetEvent(String eventId) {
    _dropSaved(eventId, _connectionIds[eventId]);
    _follows[eventId]?.close();
    _fromCore.remove(eventId);
    _histories.remove(eventId);
    _surveys.remove(eventId);
    _connected.remove(eventId);
    _connectionIds.remove(eventId);
    _coreOrder.remove(eventId);
    _settings.perEvent.remove(eventId);
    _tickets.removeWhere((t) => t.event.id == eventId);
    _public.remove(eventId);
  }

  // Notifications (P8): the participant's notifications in Notifications,
  // kept current by its live stream while signed in (ADR 0007). After the
  // stream drops, the app reconnects and fetches the list again, so what
  // was created meanwhile appears once.

  late final NotificationsApi _notificationsApi;
  List<AppNotification> _notifications = [];
  final Set<String> _readPending = {};
  final Set<String> _receivedLive = {};
  StreamSubscription<LiveEvent>? _live;
  Timer? _reconnect;
  int _failures = 0;
  bool _notificationsFailed = false;
  AppNotification? _banner;

  /// Newest first.
  List<AppNotification> get notifications =>
      [..._notifications]..sort((a, b) => b.receivedAt.compareTo(a.receivedAt));

  int get unreadCount => _notifications.where((n) => !n.read).length;

  /// Whether the last attempt to load the notifications failed.
  bool get notificationsFailed => _notificationsFailed;

  /// The newest notification received live, shown as a banner until it is
  /// opened or dismissed.
  AppNotification? get banner => _banner;

  void dismissBanner() {
    if (_banner == null) return;
    _banner = null;
    notifyListeners();
  }

  /// How long to wait before reconnecting after [failures] drops in a row.
  static Duration reconnectDelay(int failures) =>
      Duration(seconds: math.min(30, 5 * math.max(1, failures)));

  void _startNotifications() {
    _failures = 0;
    refreshNotifications();
    _connect();
    unawaited(refreshNotificationSettings());
    unawaited(_startPush());
  }

  void _stopNotifications() {
    _stopPush();
    _reconnect?.cancel();
    _reconnect = null;
    _live?.cancel();
    _live = null;
    _notifications = [];
    _readPending.clear();
    _receivedLive.clear();
    _notificationsFailed = false;
    _banner = null;
  }

  // Push (ADR 0010): only on a phone, for when the app is closed or in the
  // background. Push is a convenience: when it fails, the notification
  // center and the live banners still show everything.

  String? _pushDeviceId;
  StreamSubscription<String>? _tokenRefresh;
  StreamSubscription<Map<String, dynamic>>? _taps;
  bool _initialTapRead = false;
  final _pushOpened = StreamController<String>.broadcast();

  /// Where each opened push leads: the page of its notification.
  Stream<String> get pushOpened => _pushOpened.stream;

  /// Asks to allow notifications and registers the phone for push, once
  /// per sign-in and again whenever the push service changes its token.
  Future<void> _startPush() async {
    final push = this.push;
    final session = _session;
    if (push == null || pushDevicesApi == null || session == null) return;
    _taps ??= push.taps.listen(_openPush);
    try {
      if (!_initialTapRead) {
        _initialTapRead = true;
        final tapped = await push.initialTap();
        if (tapped != null && identical(_session, session)) _openPush(tapped);
      }
      if (!await push.requestPermission()) return;
      final token = await push.token();
      if (token == null || !identical(_session, session)) return;
      _tokenRefresh ??= push.tokenRefresh.listen(
        (token) => unawaited(_registerPush(token, _session)),
      );
      await _registerPush(token, session);
    } on Exception {
      // No push this time; the next sign-in or start tries again.
    }
  }

  Future<void> _registerPush(String token, AuthSession? session) async {
    final push = this.push;
    final api = pushDevicesApi;
    if (push == null || api == null || session == null) return;
    try {
      final deviceId = await api.register(token, push.platform);
      if (identical(_session, session)) _pushDeviceId = deviceId;
    } on NotificationsException {
      // Registered again at the next start.
    }
  }

  void _stopPush() {
    _tokenRefresh?.cancel();
    _tokenRefresh = null;
    _taps?.cancel();
    _taps = null;
    _pushDeviceId = null;
  }

  /// Removes the phone's registration, when there is one, and forgets its
  /// token.
  Future<void> _leavePush(String? deviceId) async {
    final push = this.push;
    if (push == null) return;
    try {
      if (deviceId != null) await pushDevicesApi?.remove(deviceId);
    } on NotificationsException {
      // Forgetting the token below makes Notifications remove it anyway.
    }
    try {
      await push.deleteToken();
    } on Exception {
      // Nothing more to do without the push service.
    }
  }

  /// Opens the page of the notification an opened push carries, as the
  /// notification center does, and marks it read.
  void _openPush(Map<String, dynamic> data) {
    final notification = notificationFromJson(data);
    if (notification == null) return;
    if (_notifications.any((n) => n.id == notification.id)) {
      markRead(notification);
    } else {
      // Not loaded yet: the next refresh lists it read.
      unawaited(
        _notificationsApi.markRead(notification.id).catchError((Object _) {}),
      );
    }
    _pushOpened.add(notification.target);
  }

  void _connect() {
    final session = _session;
    if (session == null) return;
    _live?.cancel();
    _live = _notificationsApi.live().listen(
      _onLive,
      onError: _onLiveEnded,
      onDone: () => _onLiveEnded(null),
      cancelOnError: true,
    );
  }

  void _onLive(LiveEvent event) {
    switch (event) {
      case LiveOpened():
        // Anything created while the stream was closed is in the list.
        _failures = 0;
        refreshNotifications();
        // The connection is back: the events shown may have been saved.
        if (connectionsStatus == ConnectionsStatus.failed) {
          unawaited(refreshConnections());
        }
      case LiveNotificationEvent(:final notification):
        _receive(notification);
    }
  }

  void _onLiveEnded(Object? error) {
    _live = null;
    if (!signedIn) return;
    // A refused session ends its stream: signing in again opens it.
    if (error is NotificationsException && error.code == 'UNAUTHORIZED') {
      return;
    }
    _failures++;
    _reconnect?.cancel();
    _reconnect = Timer(reconnectDelay(_failures), _connect);
    // The stream is open while the app is: when it drops, the events shown
    // may be saved ones, and this finds out. Once per drop, not per retry.
    final status = connectionsStatus;
    if (_failures == 1 &&
        (status == ConnectionsStatus.loaded ||
            status == ConnectionsStatus.failed)) {
      unawaited(refreshConnections());
    }
  }

  /// A notification from the live stream: added and shown as a banner,
  /// unless it is already listed.
  void _receive(AppNotification notification) {
    if (_notifications.any((n) => n.id == notification.id)) return;
    _receivedLive.add(notification.id);
    _notifications = [..._notifications, notification];
    _banner = notification;
    notifyListeners();
  }

  /// Loads the notification center again, keeping the ones marked read
  /// and the ones received live while the request was on its way.
  Future<void> refreshNotifications() async {
    final session = _session;
    if (session == null) return;
    try {
      final page = await _notificationsApi.list();
      if (!identical(_session, session)) return;
      final listed = {for (final n in page.notifications) n.id};
      for (final n in page.notifications) {
        if (_readPending.contains(n.id)) n.read = true;
      }
      _notifications = [
        ...page.notifications,
        ..._notifications.where(
          (n) => _receivedLive.contains(n.id) && !listed.contains(n.id),
        ),
      ];
      _notificationsFailed = false;
    } on NotificationsException {
      if (!identical(_session, session)) return;
      _notificationsFailed = true;
    }
    notifyListeners();
  }

  /// Marks [notification] read, here at once and then in Notifications. If
  /// that fails, the next refresh shows it unread again.
  void markRead(AppNotification notification) {
    if (_banner?.id == notification.id) _banner = null;
    // The banner and the list may hold different copies after a refresh.
    final listed = _notifications
        .where((n) => n.id == notification.id)
        .firstOrNull;
    final wasRead = notification.read && (listed?.read ?? true);
    notification.read = true;
    listed?.read = true;
    notifyListeners();
    final session = _session;
    if (wasRead || listed == null || session == null) return;
    _readPending.add(notification.id);
    _notificationsApi
        .markRead(notification.id)
        .catchError((Object _) {})
        .whenComplete(() => _readPending.remove(notification.id));
  }

  @override
  void dispose() {
    _stopPush();
    _pushOpened.close();
    _reconnect?.cancel();
    _live?.cancel();
    for (final follow in _follows.values) {
      follow.close();
    }
    super.dispose();
  }

  // Reports, confirmations and contributions (P11–P15, P20).

  ParticipantReport? lastReport;

  /// Sends a report, to Core for its events. A category that needs presence
  /// reads the position now and sends it once.
  ///
  /// Throws [ReportsException] when Core refuses it or cannot be reached, or
  /// with `LOCATION_REQUIRED` when the position cannot be read.
  Future<ParticipantReport> sendReport({
    required Event event,
    required ReportCategory category,
    VenuePlace? place,
    WaitTime? waitTime,
    CrowdLevel? crowdLevel,
    String description = '',
    ReportPhoto? photo,
  }) async {
    final text = description.trim();
    var id = 'report-${now.millisecondsSinceEpoch}';
    var confirmationRequested = category.needsPresence;
    final api = reportsApi;
    if (api != null && sendsToCore(event)) {
      LatLng? here;
      if (category.needsPresence) {
        // The position that opened the form, so it is read only once.
        here = _position ?? await deviceLocation.approximate();
        if (here == null) throw const ReportsException('LOCATION_REQUIRED');
      }
      final receipt = await api.submit(
        event.id,
        ReportDraft(
          categoryCode: category.code,
          description: text.isEmpty ? null : text,
          crowdLevel: crowdLevel?.name.toUpperCase(),
          queuePoint: place?.name,
          waitMinutes: waitTime?.minutes,
          location: here,
          photo: photo,
        ),
      );
      id = receipt.id;
      _position = null;
      confirmationRequested = receipt.confirmationRequested;
    }
    final report = ParticipantReport(
      id: id,
      eventId: event.id,
      category: category,
      place: place,
      sentAt: now,
      waitTime: waitTime,
      crowdLevel: crowdLevel,
      description: text,
      confirmationRequested: confirmationRequested,
    );
    lastReport = report;
    _contributions.add(
      Contribution(
        id: report.id,
        kind: ContributionKind.report,
        eventId: event.id,
        eventName: event.name,
        title: report.title,
        status: confirmationRequested
            ? 'Enviado · a pedir confirmação a quem está perto'
            : 'Enviado à organização',
        at: now,
        tone: AppTagTone.warning,
      ),
    );
    notifyListeners();
    return report;
  }

  ConfirmationRequest? confirmationRequest(String id) =>
      _confirmations.where((c) => c.id == id).firstOrNull;

  /// The request to confirm Core's report [reportId], read from Core the
  /// first time; null when this participant was not asked about it or Core
  /// cannot be reached.
  Future<ConfirmationRequest?> loadConfirmationRequest(String reportId) async {
    final known = confirmationRequest(reportId);
    final api = reportsApi;
    if (known != null || api == null || !_coreId.hasMatch(reportId)) {
      return known;
    }
    final ConfirmationPrompt prompt;
    try {
      prompt = await api.confirmation(reportId);
    } on ReportsException {
      return null;
    }
    final category = ReportCategory.values
        .where((c) => c.code == prompt.categoryCode)
        .firstOrNull;
    if (category == null) return null;
    final request = ConfirmationRequest(
      id: prompt.reportId,
      eventId: prompt.eventId,
      eventName: prompt.eventName,
      category: category,
      title: _confirmationTitle(category, prompt),
      detail: _confirmationDetail(category, prompt),
      reportedAt: prompt.reportedAt,
    );
    request.answer = switch (prompt.answer) {
      'YES' => ConfirmationAnswer.yes,
      'NO' => ConfirmationAnswer.no,
      _ => null,
    };
    _confirmations.add(request);
    notifyListeners();
    return request;
  }

  static String _confirmationTitle(
    ReportCategory category,
    ConfirmationPrompt prompt,
  ) => switch ((category, prompt.queuePoint)) {
    (ReportCategory.queue, final String point) => 'Fila · $point',
    _ => category.label,
  };

  static String _confirmationDetail(
    ReportCategory category,
    ConfirmationPrompt prompt,
  ) {
    final level = CrowdLevel.values
        .where((l) => l.name.toUpperCase() == prompt.crowdLevel)
        .firstOrNull;
    if (level != null) return 'Lotação ${level.label.toLowerCase()}';
    final minutes = prompt.waitMinutes;
    if (minutes != null) {
      return WaitTime.values
              .where((w) => w.minutes == minutes)
              .firstOrNull
              ?.sentence ??
          'Espera de cerca de $minutes minutos';
    }
    return 'Reportado perto de ti';
  }

  /// Answers [request]; to Core, from the position read for it, for Core's
  /// reports. "Não consigo ver daqui" is not sent.
  ///
  /// Throws [ReportsException] when Core refuses it or cannot be reached.
  Future<void> answerConfirmation(
    ConfirmationRequest request,
    ConfirmationAnswer answer,
  ) async {
    final api = reportsApi;
    if (api != null &&
        _coreId.hasMatch(request.id) &&
        answer != ConfirmationAnswer.cantSee) {
      try {
        await api.answer(
          request.id,
          answer == ConfirmationAnswer.yes ? 'YES' : 'NO',
          _position,
        );
      } finally {
        _position = null;
      }
    }
    request.answer = answer;
    _position = null;
    if (answer != ConfirmationAnswer.cantSee) {
      _contributions.add(
        Contribution(
          id: 'confirmation-${request.id}',
          kind: ContributionKind.confirmation,
          eventId: request.eventId,
          eventName: request.eventName,
          title: request.title,
          status: answer == ConfirmationAnswer.yes
              ? 'Respondeste Sim'
              : 'Respondeste Não',
          at: now,
          tone: AppTagTone.info,
        ),
      );
    }
    notifyListeners();
  }

  Recognition? recognition(String id) =>
      _recognitions.where((r) => r.id == id).firstOrNull;

  /// The recognition [id], read from Core with the participant's history
  /// when it is not known yet; null when it is not theirs or Core cannot be
  /// reached.
  Future<Recognition?> loadRecognition(String id) async {
    final known = recognition(id);
    if (known != null || reportsApi == null || !_coreId.hasMatch(id)) {
      return known;
    }
    try {
      await loadContributions();
    } on ReportsException {
      return null;
    }
    return recognition(id);
  }

  /// Replaces the history with the participant's reports and answers in
  /// Core, which also brings the recognitions they received. Without Core
  /// the history stays on this device (demo data).
  ///
  /// Throws [ReportsException] when Core cannot be reached.
  Future<void> loadContributions() async {
    final api = reportsApi;
    if (api == null || !signedIn) return;
    final found = await api.contributions();
    final contributions = <Contribution>[];
    final recognitions = <Recognition>[];
    for (final c in found) {
      final category = ReportCategory.values
          .where((r) => r.code == c.categoryCode)
          .firstOrNull;
      if (category == null) continue;
      final eventName = eventById(c.eventId)?.name ?? c.eventName ?? 'Evento';
      final description = c.description?.trim() ?? '';
      final title = description.isEmpty ? category.label : description;
      final recognition = c.recognition;
      if (recognition != null) {
        recognitions.add(
          Recognition(
            id: recognition.id,
            eventId: c.eventId,
            organizer: eventName,
            eventName: eventName,
            reportTitle: title,
            category: category,
            reportedAt: c.at,
            resolvedAfter: switch (recognition.resolvedAfterMinutes) {
              final int minutes => Duration(minutes: minutes),
              null => null,
            },
            alertReach: recognition.reachedUsers,
          ),
        );
      }
      final helpful = recognition != null;
      final resolved = c.incidentStatus == 'RESOLVED';
      contributions.add(
        Contribution(
          id: c.id,
          kind: c.type == 'CONFIRMATION'
              ? ContributionKind.confirmation
              : helpful
              ? ContributionKind.helpful
              : ContributionKind.report,
          eventId: c.eventId,
          eventName: eventName,
          title: title,
          status: _contributionStatus(c),
          at: c.at,
          tone: helpful || resolved
              ? AppTagTone.success
              : c.type == 'CONFIRMATION' || c.confirmed
              ? AppTagTone.info
              : AppTagTone.warning,
          route: helpful ? '/recognition/${recognition.id}' : null,
        ),
      );
    }
    _contributions = contributions;
    _recognitions = recognitions;
    notifyListeners();
  }

  /// "Confirmado por 6 pessoas · agrupado num incidente", "Respondeste Sim ·
  /// confirmado", or what the organization did after marking it as helpful.
  static String _contributionStatus(CoreContribution c) {
    final recognition = c.recognition;
    final reached = recognition?.reachedUsers ?? 0;
    final alert = reached > 0
        ? 'enviou um alerta a ${formatCount(reached)} '
              '${reached == 1 ? 'pessoa' : 'pessoas'}'
        : null;
    if (recognition != null) {
      return switch (recognition.impact) {
        'INCIDENT_RESOLVED' when alert != null =>
          'A organização resolveu-o e $alert',
        'INCIDENT_RESOLVED' => 'A organização resolveu-o',
        _ when alert != null => 'A organização $alert',
        _ => 'A organização marcou-o como útil',
      };
    }
    final parts = <String>[
      if (c.type == 'CONFIRMATION')
        c.answer == 'YES' ? 'Respondeste Sim' : 'Respondeste Não'
      else if (c.confirmedBy > 0)
        'Confirmado por ${formatCount(c.confirmedBy)} '
            '${c.confirmedBy == 1 ? 'pessoa' : 'pessoas'}',
      if (c.type == 'CONFIRMATION' && c.confirmed) 'confirmado',
      switch (c.incidentStatus) {
        'RESOLVED' => 'resolvido',
        'OPEN' || 'ACKNOWLEDGED' => 'agrupado num incidente',
        _ => '',
      },
    ].where((p) => p.isNotEmpty).toList();
    if (parts.isEmpty) return 'Enviado à organização';
    final text = parts.join(' · ');
    return '${text[0].toUpperCase()}${text.substring(1)}';
  }

  /// Newest first.
  List<Contribution> get contributions =>
      [..._contributions]..sort((a, b) => b.at.compareTo(a.at));

  // Organizer requests (P17).

  /// The organization's requests to the participants of [eventId], newest
  /// first.
  List<Survey> surveysFor(String eventId) => _surveys[eventId] ?? const [];

  /// Answers [survey] with an option or an idea: in Core for its events, on
  /// the device for a demo one. Throws an [EventsException] when Core
  /// refuses it.
  Future<void> answerSurvey(Survey survey, String answer) async {
    final saved = _coreId.hasMatch(survey.id)
        ? await _eventsApi.answerSurvey(survey.id, answer)
        : answer.trim();
    final list = _surveys[survey.eventId];
    if (list == null) return;
    _surveys[survey.eventId] = [
      for (final s in list) s.id == survey.id ? s.answered(saved) : s,
    ];
    notifyListeners();
  }

  // Ticket import (P2 → P2a / P2b). With [ticketsApi], a PDF is sent to
  // Core; without it, files are "read" with demo data: a PDF matches a
  // registered event, an image gives a misread event code.

  /// The file being imported when its event code has to be typed (P2b).
  TicketImport? pendingImport;

  /// The ticket added by the last import (P2a).
  Ticket? lastImported;

  static const _demoCode = 'FADO-2026';

  /// Imports a ticket PDF.
  ///
  /// Throws [TicketsApiException] when Core refuses it or cannot be reached.
  /// A ticket that another account already has ends as
  /// [ImportOutcome.linkedToAnotherAccount].
  Future<ImportOutcome> importPdf(Uint8List bytes, String fileName) =>
      _importFile(bytes, fileName, TicketOrigin.pdf);

  /// Imports a screenshot or a photo of a ticket, as [importPdf] does a PDF.
  /// Without Core, the demo "reads" a misspelled event code.
  Future<ImportOutcome> importImage(Uint8List bytes, String fileName) {
    if (ticketsApi == null) {
      pendingImport = const TicketImport(
        fileName: 'bilhete-fado.jpg',
        origin: TicketOrigin.image,
        readCode: 'FADO-2O26',
      );
      notifyListeners();
      return Future.value(ImportOutcome.needsEventCode);
    }
    return _importFile(bytes, fileName, TicketOrigin.image);
  }

  Future<ImportOutcome> _importFile(
    Uint8List bytes,
    String fileName,
    TicketOrigin origin,
  ) async {
    final api = ticketsApi;
    if (api == null) return _addTicket(_demoCode, origin);
    final TicketUploadResult result;
    try {
      result = await api.upload(bytes, fileName);
    } on TicketsApiException catch (e) {
      if (!e.alreadyImported) rethrow;
      pendingImport = null;
      notifyListeners();
      return ImportOutcome.linkedToAnotherAccount;
    }
    switch (result) {
      case TicketConnected():
        return _addConnected(result, origin);
      case TicketWithoutQrCode():
        pendingImport = null;
        notifyListeners();
        return ImportOutcome.noQrCode;
      case TicketNeedsEventCode(:final importId):
        pendingImport = TicketImport(
          fileName: fileName,
          origin: origin,
          importId: importId,
        );
        notifyListeners();
        return ImportOutcome.needsEventCode;
    }
  }

  ImportOutcome _addConnected(TicketConnected result, TicketOrigin origin) {
    final event = Event(
      id: result.eventId,
      name: result.eventName,
      venue: result.venueName,
      city: '',
      start: result.start,
      doorsOpen: result.doorsOpen,
      art: const EventArt(Color(0xFF3C50AA), Color(0xFF14142D)),
    );
    final ticket = Ticket(
      id: result.ticketId ?? result.connectionId,
      event: event,
      origin: origin,
      importedAt: now,
      gate: result.gate,
      seat: result.seat,
      // A ticket Core stores always has its entry code.
      hasEntryCode: true,
    );
    _tickets
      ..removeWhere((t) => t.event.id == event.id)
      ..add(ticket);
    _connectionIds[event.id] = result.connectionId;
    _left.remove(event.id);
    lastImported = ticket;
    pendingImport = null;
    notifyListeners();
    // Core's list has the event's change and alerts, which the import did not give.
    unawaited(refreshConnections());
    return ImportOutcome.added;
  }

  /// Completes [pendingImport] with the event code printed on the ticket.
  ///
  /// With [ticketsApi] and a pending import in Core, Core decides the event
  /// from the code. A code that matches no event, an import that expired and
  /// a ticket that another account has end as an [ImportOutcome]; any other
  /// failure throws [TicketsApiException] and keeps the import to try again.
  Future<ImportOutcome> submitEventCode(String code) async {
    final api = ticketsApi;
    final importId = pendingImport?.importId;
    if (api == null || importId == null) {
      final origin = pendingImport?.origin ?? TicketOrigin.pdf;
      final outcome = _addTicket(code, origin);
      if (outcome != ImportOutcome.added) notifyListeners();
      return outcome;
    }
    try {
      final origin = pendingImport?.origin ?? TicketOrigin.pdf;
      return _addConnected(
        await api.submitEventCode(importId, code.trim()),
        origin,
      );
    } on TicketsApiException catch (e) {
      final outcome = e.eventNotOnCrowded
          ? ImportOutcome.eventNotOnCrowded
          : e.importNotFound
          ? ImportOutcome.importExpired
          : e.alreadyImported
          ? ImportOutcome.linkedToAnotherAccount
          : null;
      if (outcome == null) rethrow;
      pendingImport = null;
      notifyListeners();
      return outcome;
    }
  }

  ImportOutcome _addTicket(String code, TicketOrigin origin) {
    final normalized = code.trim().toUpperCase();
    final event = _registered.values
        .where((e) => e.eventCode == normalized)
        .firstOrNull;
    if (event == null) {
      pendingImport = null;
      return ImportOutcome.eventNotOnCrowded;
    }
    final existing = ticketFor(event.id);
    if (existing != null) {
      // Importing the same ticket again changes nothing.
      lastImported = existing;
      pendingImport = null;
      notifyListeners();
      return ImportOutcome.added;
    }
    final ticket = Ticket(
      id: 't-${event.id}-${now.millisecondsSinceEpoch}',
      event: event,
      origin: origin,
      importedAt: now,
      gate: 'Principal',
      seat: 'Plateia D-14',
      codeReference: '7730',
    );
    _tickets.add(ticket);
    _left.remove(event.id);
    lastImported = ticket;
    pendingImport = null;
    notifyListeners();
    return ImportOutcome.added;
  }

  /// "Não é o teu evento? Remover" in P2a: removes the ticket just imported,
  /// in Core too, so the same code can be imported again. Returns an error
  /// message, or null when it was removed.
  Future<String?> undoImport() async {
    final ticket = lastImported;
    if (ticket == null) return null;
    final error = await _removeInCore(ticket.event.id);
    if (error != null) return error;
    // A load of Core's list may have replaced the ticket while it waited.
    _tickets.removeWhere((t) => t.event.id == ticket.event.id);
    _connectionIds.remove(ticket.event.id);
    lastImported = null;
    notifyListeners();
    if (connectionsApi != null) unawaited(refreshConnections());
    return null;
  }
}

/// Makes the [AppStore] available to the widget tree.
class AppStoreScope extends InheritedNotifier<AppStore> {
  const AppStoreScope({
    super.key,
    required AppStore store,
    required super.child,
  }) : super(notifier: store);
}

/// An event's live stream, shared by the pages that show it.
class _EventFollow {
  int pages = 1;
  StreamSubscription<EventPage>? stream;
  Timer? retry;
  int failures = 0;

  /// The newest page the stream sent.
  EventPage? latest;

  void close() {
    retry?.cancel();
    retry = null;
    stream?.cancel();
    stream = null;
  }
}
