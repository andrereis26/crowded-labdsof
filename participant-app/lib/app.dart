import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:go_router/go_router.dart';

import 'data/app_store.dart';
import 'data/auth_api.dart';
import 'data/connections_api.dart';
import 'data/notification_settings_api.dart';
import 'data/push_api.dart';
import 'data/reports_api.dart';
import 'dev/component_gallery.dart';
import 'data/models.dart';
import 'data/offline_cache.dart';
import 'data/tickets_api.dart';
import 'screens/account/account_screen.dart';
import 'screens/account/delete_account_screen.dart';
import 'screens/account/location_screen.dart';
import 'screens/account/notification_preferences_screen.dart';
import 'screens/auth/sign_in_screen.dart';
import 'screens/account/contributions_screen.dart';
import 'screens/event/change_detail_screen.dart';
import 'screens/event/change_history_screen.dart';
import 'screens/event/directions_screen.dart';
import 'screens/event/entry_code_screen.dart';
import 'screens/event/estimates_screen.dart';
import 'screens/event/event_screen.dart';
import 'screens/event/left_event_screen.dart';
import 'screens/import/access_code_screen.dart';
import 'screens/import/import_result_screens.dart';
import 'screens/import/import_screen.dart';
import 'screens/notifications/live_banner.dart';
import 'screens/notifications/notifications_screen.dart';
import 'screens/report/recognition_screen.dart';
import 'screens/report/report_result_screen.dart';
import 'screens/report/report_screen.dart';
import 'screens/requests/requests_screen.dart';
import 'screens/shared/shell.dart';
import 'screens/wallet/wallet_screen.dart';
import 'ui/ui.dart';

/// Routes of the participant app. Screen codes (P1…) refer to the mockups.
GoRouter buildRouter({
  required AppStore store,
  String initialLocation = '/events',
}) => GoRouter(
  initialLocation: initialLocation,
  refreshListenable: store,
  redirect: (context, state) {
    // While the session of an earlier visit is picked up, a loading page
    // keeps the address to come back to.
    final atStart = state.matchedLocation == '/starting';
    if (store.restoring) {
      if (atStart) return null;
      return Uri(
        path: '/starting',
        queryParameters: {'from': state.uri.toString()},
      ).toString();
    }
    if (atStart) return state.uri.queryParameters['from'] ?? '/events';
    // Signed-out users only see C1; signed-in users skip it.
    final atSignIn = state.matchedLocation == '/sign-in';
    if (!store.signedIn) return atSignIn ? null : '/sign-in';
    if (atSignIn) return '/events';
    // Event pages are only shown to connected participants.
    final eventId = state.pathParameters['id'];
    if (state.matchedLocation.startsWith('/event/') &&
        eventId != null &&
        store.eventById(eventId) != null &&
        !store.isConnected(eventId)) {
      return '/disconnected/$eventId';
    }
    return null;
  },
  routes: [
    GoRoute(path: '/starting', builder: (context, state) => const _Starting()),
    GoRoute(
      path: '/sign-in',
      builder: (context, state) => const SignInScreen(), // C1
    ),
    StatefulShellRoute.indexedStack(
      builder: (context, state, shell) => AppShell(navigationShell: shell),
      branches: [
        StatefulShellBranch(
          routes: [
            GoRoute(
              path: '/events',
              builder: (context, state) => const WalletScreen(), // P1
            ),
          ],
        ),
        StatefulShellBranch(
          routes: [
            GoRoute(
              path: '/account',
              builder: (context, state) => const AccountScreen(), // C0
              routes: [
                GoRoute(
                  path: 'contributions',
                  builder: (context, state) =>
                      const ContributionsScreen(), // P20
                ),
              ],
            ),
          ],
        ),
      ],
    ),
    GoRoute(
      path: '/account/notifications',
      builder: (context, state) => const NotificationPreferencesScreen(), // C2
    ),
    GoRoute(
      path: '/account/location',
      builder: (context, state) => const LocationScreen(),
    ),
    GoRoute(
      path: '/account/delete',
      builder: (context, state) => const DeleteAccountScreen(), // C3
    ),
    GoRoute(
      path: '/notifications',
      builder: (context, state) => const NotificationsScreen(), // P8
    ),
    GoRoute(
      path: '/import',
      builder: (context, state) => const ImportScreen(), // P2
      routes: [
        GoRoute(
          path: 'added',
          builder: (context, state) => const TicketAddedScreen(), // P2a
        ),
        GoRoute(
          path: 'code',
          builder: (context, state) => const EventCodeScreen(), // P2b
        ),
        GoRoute(
          path: 'error/:reason',
          builder: (context, state) => ImportErrorScreen(
            outcome: ImportErrorScreen.outcomeFor(
              state.pathParameters['reason']!,
            ),
          ), // P2b
        ),
      ],
    ),
    GoRoute(
      path: '/access-code',
      builder: (context, state) => const AccessCodeScreen(), // P21
    ),
    GoRoute(
      path: '/disconnected/:id',
      builder: (context, state) =>
          LeftEventScreen(eventId: state.pathParameters['id']!), // P8
    ),
    // "Reportar" in the tab bar, the header or the floating button: the
    // report form of the event in progress, or of the next one today.
    GoRoute(
      path: '/report',
      redirect: (context, state) {
        final event = store.eventsToday.firstOrNull;
        return event == null ? '/events' : '/event/${event.id}/report';
      },
    ),
    GoRoute(
      path: '/event/:id',
      // go_router shows pages without a transition here; the event's card
      // needs one to rise from the wallet to the top of its page.
      pageBuilder: (context, state) => CustomTransitionPage(
        key: state.pageKey,
        transitionDuration: AppMotion.of(context, AppMotion.slow),
        reverseTransitionDuration: AppMotion.of(context, AppMotion.base),
        transitionsBuilder: (context, animation, _, child) =>
            FadeTransition(opacity: animation, child: child),
        child: EventScreen(
          eventId: state.pathParameters['id']!,
          confirmationId: state.uri.queryParameters['confirm'],
        ),
      ), // P5, P10, P13
      routes: [
        GoRoute(
          path: 'report',
          builder: (context, state) => ReportScreen(
            eventId: state.pathParameters['id']!,
            category: ReportCategory.values
                .asNameMap()[state.uri.queryParameters['category']],
          ), // P11
        ),
        GoRoute(
          path: 'report-result',
          builder: (context, state) => ReportResultScreen(
            eventId: state.pathParameters['id']!,
            away: state.uri.queryParameters['status'] == 'away',
          ), // P12
        ),
        GoRoute(
          path: 'estimates',
          builder: (context, state) =>
              EstimatesScreen(eventId: state.pathParameters['id']!), // P14
        ),
        GoRoute(
          path: 'requests',
          builder: (context, state) =>
              RequestsScreen(eventId: state.pathParameters['id']!), // P17
        ),
        GoRoute(
          path: 'directions',
          builder: (context, state) =>
              DirectionsScreen(eventId: state.pathParameters['id']!), // P18
        ),
        GoRoute(
          path: 'code',
          builder: (context, state) =>
              EntryCodeScreen(eventId: state.pathParameters['id']!), // P19
        ),
        GoRoute(
          path: 'history',
          builder: (context, state) =>
              ChangeHistoryScreen(eventId: state.pathParameters['id']!), // P6
        ),
        GoRoute(
          path: 'change/:changeId',
          builder: (context, state) => ChangeDetailScreen(
            eventId: state.pathParameters['id']!,
            changeId: state.pathParameters['changeId']!,
          ), // P7
        ),
      ],
    ),
    GoRoute(
      path: '/recognition/:id',
      builder: (context, state) =>
          RecognitionScreen(recognitionId: state.pathParameters['id']!), // P15
    ),
    GoRoute(
      path: '/dev/components',
      builder: (context, state) => const ComponentGallery(),
    ),
  ],
);

class CrowdedApp extends StatefulWidget {
  const CrowdedApp({
    super.key,
    this.store,
    this.initialLocation = '/events',
    this.push,
  });

  final AppStore? store;
  final String initialLocation;

  /// The phone's push service; null in a browser or without Firebase.
  final PushMessaging? push;

  @override
  State<CrowdedApp> createState() => _CrowdedAppState();
}

class _CrowdedAppState extends State<CrowdedApp> {
  late final AppStore _store = widget.store ?? _withCore();

  /// The store with Core's session, ticket import and connections. It picks
  /// up the session of an earlier visit before the first page asks for it.
  AppStore _withCore() {
    final auth = HttpAuthApi();
    final store = AppStore(
      auth: auth,
      ticketsApi: HttpTicketsApi(client: auth.client()),
      connectionsApi: HttpConnectionsApi(client: auth.client()),
      settingsApi: HttpNotificationSettingsApi(client: auth.client),
      push: widget.push,
      pushDevicesApi: HttpPushDevicesApi(client: auth.client),
      offlineCache: SecureOfflineCache(),
      reportsApi: HttpReportsApi(client: auth.client()),
    );
    unawaited(store.restoreSession());
    return store;
  }

  late final GoRouter _router = buildRouter(
    store: _store,
    initialLocation: widget.initialLocation,
  );

  /// An opened push shows its notification's page, as a tap in the
  /// notification center does.
  late final StreamSubscription<String> _pushOpened = _store.pushOpened.listen(
    _router.push,
  );

  @override
  void initState() {
    super.initState();
    _pushOpened;
  }

  @override
  void dispose() {
    _pushOpened.cancel();
    _router.dispose();
    if (widget.store == null) _store.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AppStoreScope(
      store: _store,
      child: MaterialApp.router(
        title: 'Crowded',
        debugShowCheckedModeBanner: false,
        theme: AppTheme.light(),
        locale: const Locale('pt', 'PT'),
        supportedLocales: const [Locale('pt', 'PT')],
        localizationsDelegates: GlobalMaterialLocalizations.delegates,
        routerConfig: _router,
        // Live banners show above every page (P8).
        builder: (context, child) => AppFocusRing(
          child: LiveBannerHost(
            onOpen: (location) => _router.push(location),
            child: child ?? const SizedBox.shrink(),
          ),
        ),
      ),
    );
  }
}

/// Shown for a moment at start-up, while the session of an earlier visit is
/// picked up.
class _Starting extends StatelessWidget {
  const _Starting();

  @override
  Widget build(BuildContext context) => Scaffold(
    backgroundColor: AppColors.surface,
    body: Center(
      child: Semantics(
        label: 'A carregar',
        child: const CircularProgressIndicator(),
      ),
    ),
  );
}
