import 'dart:async';

import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:latlong2/latlong.dart';

import '../../data/app_store.dart';
import '../../data/models.dart';
import '../../data/routing_api.dart';
import '../../data/transport_api.dart';
import '../../ui/ui.dart';
import '../../utils/pt_format.dart';
import '../shared/shell.dart';
import 'event_loading.dart';
import 'event_widgets.dart';
import 'location_request_sheet.dart';
import 'venue_map.dart';

const _unavailable = 'Os dados em direto não estão disponíveis.';

/// P18 · Como chegar ao local: the map with the venue, the route from the
/// participant when they allow it, and the operator's arrivals near it.
class DirectionsScreen extends StatefulWidget {
  const DirectionsScreen({super.key, required this.eventId});

  final String eventId;

  @override
  State<DirectionsScreen> createState() => _DirectionsScreenState();
}

enum _Load { idle, loading, loaded, failed }

class _DirectionsScreenState extends State<DirectionsScreen>
    with RefreshesEvent<DirectionsScreen> {
  @override
  String eventIdOf(DirectionsScreen widget) => widget.eventId;

  _Load _transportLoad = _Load.idle;
  NearbyTransport? _transport;
  LatLng? _transportFor;

  bool _mapUnavailable = false;

  bool _locating = false;
  bool _locationFailed = false;
  LatLng? _origin;
  RouteEstimate? _walk;
  RouteEstimate? _car;
  bool _routeFailed = false;

  /// Asks for the arrivals once for each location the event has.
  void _ensureTransport(Event event) {
    final venue = event.location;
    if (venue == null || venue == _transportFor) return;
    _transportFor = venue;
    WidgetsBinding.instance.addPostFrameCallback((_) => _loadTransport(event));
  }

  Future<void> _loadTransport(Event event) async {
    final venue = event.location;
    if (!mounted || venue == null) return;
    final store = AppStore.read(context);
    setState(() => _transportLoad = _Load.loading);
    try {
      final found = await store.loadTransport(event.id, venue);
      if (!mounted) return;
      setState(() {
        _transport = found;
        _transportLoad = _Load.loaded;
      });
    } on TransportException {
      if (!mounted) return;
      setState(() {
        // The last valid answer stays, with its time.
        _transport = store.lastTransport(event.id);
        _transportLoad = _Load.failed;
      });
    }
  }

  /// Asks for consent, reads the position once and asks for both routes.
  Future<void> _showRoute(Event event) async {
    final venue = event.location;
    if (venue == null || _locating) return;
    final store = AppStore.read(context);
    if (!store.directionsLocationAllowed) {
      final allowed = await showLocationRequest(
        context,
        event.name,
        purpose: LocationPurpose.directions,
      );
      if (!allowed || !mounted) return;
      store.allowDirectionsLocation();
    }
    setState(() {
      _locating = true;
      _locationFailed = false;
      _routeFailed = false;
    });
    final origin = await store.deviceLocation.approximate();
    if (!mounted) return;
    if (origin == null) {
      setState(() {
        _locating = false;
        _locationFailed = true;
      });
      return;
    }
    Future<RouteEstimate?> estimate(TravelMode mode) async {
      try {
        return await store.routingApi.route(origin, venue, mode);
      } on RoutingException {
        return null;
      }
    }

    final walk = await estimate(TravelMode.walk);
    final car = await estimate(TravelMode.car);
    final failed = walk == null && car == null;
    if (!mounted) return;
    setState(() {
      _locating = false;
      _origin = origin;
      _walk = walk;
      _car = car;
      _routeFailed = failed;
    });
  }

  Future<void> _openInMaps(Event event) async {
    final point = event.location;
    if (point == null) return;
    final url = Uri.parse(
      'https://www.openstreetmap.org/?mlat=${point.latitude}'
      '&mlon=${point.longitude}'
      '#map=17/${point.latitude}/${point.longitude}',
    );
    final opened = await AppStore.read(context).openUrl(url);
    if (!opened && mounted) {
      showMessage(context, 'Não foi possível abrir o mapa');
    }
  }

  @override
  Widget build(BuildContext context) {
    final store = AppStore.of(context);
    final event = store.eventById(widget.eventId);
    if (event == null) {
      return AppPage(
        children: [missingEventState(context, store, widget.eventId)],
      );
    }
    _ensureTransport(event);
    final venue = _venuePanel(event);
    final route = _routePrompt(event);
    final transport = _transportPanel(store, event);
    final openMap = event.location == null
        ? null
        : AppButton.secondary(
            label: 'Abrir no mapa',
            trailingIcon: Icons.open_in_new,
            onPressed: () => _openInMaps(event),
          );

    if (isDesktopLayout(context)) {
      return Scaffold(
        appBar: const CrowdedWebHeader(currentIndex: Sections.wallet),
        body: ListView(
          padding: const EdgeInsets.symmetric(vertical: 40),
          children: [
            Center(
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 1200),
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 40),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    spacing: AppSpacing.xxl,
                    children: [
                      AppBreadcrumbs(
                        items: [
                          AppBreadcrumb(
                            'Os meus eventos',
                            onTap: () => context.go('/events'),
                          ),
                          AppBreadcrumb(
                            event.name,
                            onTap: () => context.go('/event/${event.id}'),
                          ),
                          const AppBreadcrumb('Como chegar'),
                        ],
                      ),
                      Semantics(
                        container: true,
                        header: true,
                        child: Text(
                          'Como chegar ao ${event.name}',
                          style: AppTextStyles.title.copyWith(
                            fontSize: 28,
                            letterSpacing: -0.28,
                          ),
                        ),
                      ),
                      Row(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        spacing: 24,
                        children: [
                          Expanded(
                            flex: 680,
                            child: _map(event, height: 560, desktop: true),
                          ),
                          Expanded(
                            flex: 416,
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.stretch,
                              spacing: AppSpacing.lg,
                              children: [venue, ?route, transport, ?openMap],
                            ),
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ],
        ),
      );
    }

    return AppPage(
      title: 'Como chegar',
      showReportButton: true,
      children: [_map(event), venue, ?route, transport, ?openMap],
    );
  }

  Widget _map(Event event, {double height = 230, bool desktop = false}) {
    final point = event.location;
    if (point == null || _mapUnavailable) {
      return const MutedNotice(
        icon: Icons.map_outlined,
        title: 'Mapa indisponível',
        message: '$_unavailable Usa a morada do local.',
      );
    }
    return VenueMap(
      venue: point,
      venueLabel: event.venue,
      origin: _origin,
      originLabel: desktop ? 'Estás aqui' : null,
      path: _walk?.path ?? _car?.path ?? const [],
      height: height,
      radius: desktop ? const Radius.circular(18) : AppRadii.card,
      onUnavailable: () => setState(() => _mapUnavailable = true),
    );
  }

  Widget _venuePanel(Event event) {
    return AppListGroup(
      children: [
        AppListTile(
          leading: const AppIconBadge(
            icon: Icons.location_on_outlined,
            iconSize: 20,
            dark: true,
          ),
          title: event.venue,
          subtitle: [
            event.address ?? event.city,
            if (event.doorsOpen != null)
              'portas abrem às ${formatTime(event.doorsOpen!)}',
          ].where((part) => part.isNotEmpty).join(' · '),
          strong: true,
        ),
      ],
    );
  }

  /// The way to ask for the route, or what went wrong asking.
  Widget? _routePrompt(Event event) {
    if (event.location == null) return null;
    if (_locating) return const AppLoadingState(message: 'A obter a posição');
    if (_origin != null && !_locationFailed && !_routeFailed) return null;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      spacing: AppSpacing.md,
      children: [
        if (_locationFailed)
          const MutedNotice(
            icon: Icons.location_off_outlined,
            title: 'Sem localização',
            message:
                'Não foi possível obter a tua localização. Podes tentar de '
                'novo.',
          ),
        AppButton.secondary(
          label: 'Ver o caminho desde onde estou',
          icon: Icons.my_location,
          onPressed: () => _showRoute(event),
        ),
      ],
    );
  }

  Widget _transportPanel(AppStore store, Event event) {
    if (event.location == null) {
      return const MutedNotice(
        icon: Icons.directions_outlined,
        title: 'Sem informação de transportes',
        message: _unavailable,
      );
    }
    final found = _transport;
    final failed = _transportLoad == _Load.failed;
    if (found == null) {
      return switch (_transportLoad) {
        _Load.failed => Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          spacing: AppSpacing.md,
          children: [
            const MutedNotice(
              icon: Icons.directions_bus_outlined,
              title: 'Transportes indisponíveis',
              message: '$_unavailable Usa a morada do local.',
            ),
            AppButton.secondary(
              label: 'Tentar de novo',
              onPressed: () => _loadTransport(event),
            ),
          ],
        ),
        _ => const AppLoadingState(message: 'A carregar os transportes'),
      };
    }
    if (found.isEmpty && _walk == null && _car == null) {
      return MutedNotice(
        icon: Icons.directions_outlined,
        title: 'Sem paragens perto do recinto',
        message:
            'A ${found.operator} não tem paragens perto do recinto. Usa o '
            'mapa para ver o melhor caminho.',
      );
    }
    final now = store.now;
    final rows = <Widget>[
      for (final line in found.lines)
        if (_upcoming(line, now) case final upcoming?)
          _ArrivalRow(line: upcoming, now: now),
      for (final text in found.generalDisruptions) _DisruptionRow(title: text),
      if (_walk != null)
        _RouteRow(icon: Icons.directions_walk, title: 'A pé', estimate: _walk!),
      if (_car != null)
        _RouteRow(
          icon: Icons.directions_car_outlined,
          title: 'Carro ou TVDE',
          estimate: _car!,
        ),
    ];
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      spacing: AppSpacing.md,
      children: [
        if (_routeFailed)
          const MutedNotice(
            icon: Icons.alt_route,
            title: 'Percurso indisponível',
            message: _unavailable,
          ),
        if (rows.isNotEmpty)
          AppPanel(
            padding: const EdgeInsets.symmetric(
              horizontal: AppSpacing.xl,
              vertical: 2,
            ),
            spacing: 0,
            children: [
              for (final (i, row) in rows.indexed)
                _Divided(divider: i < rows.length - 1, child: row),
            ],
          ),
        if (failed) ...[
          const MutedNotice(
            icon: Icons.directions_bus_outlined,
            title: 'Transportes desatualizados',
            message:
                '$_unavailable Mostramos o último que recebemos da operadora.',
          ),
          AppButton.secondary(
            label: 'Tentar de novo',
            onPressed: () => _loadTransport(event),
          ),
        ],
        SourceLabel(
          source: '${found.operator} (horários GTFS)',
          updatedAt: found.updatedAt,
          now: now,
          updated: true,
          stale: failed,
        ),
      ],
    );
  }
}

/// [line] without the arrivals that already happened, which a kept answer
/// can hold; null when none is left.
LineArrivals? _upcoming(LineArrivals line, DateTime now) {
  final next = [
    for (final at in line.next)
      if (!at.isBefore(now)) at,
  ];
  if (next.isEmpty) return null;
  if (next.length == line.next.length) return line;
  return LineArrivals(
    line: line.line,
    headsign: line.headsign,
    stopName: line.stopName,
    next: next,
    disruption: line.disruption,
  );
}

class _Divided extends StatelessWidget {
  const _Divided({required this.divider, required this.child});

  final bool divider;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(vertical: 13),
      decoration: divider
          ? const BoxDecoration(
              border: Border(bottom: BorderSide(color: AppColors.border)),
            )
          : null,
      child: child,
    );
  }
}

/// "Autocarro 3708 · Cais do Sodré · 08:05 · 08:20 · em 5 min".
class _ArrivalRow extends StatelessWidget {
  const _ArrivalRow({required this.line, required this.now});

  final LineArrivals line;
  final DateTime now;

  @override
  Widget build(BuildContext context) {
    final times = line.next.map(formatTime).join(' · ');
    final disruption = line.disruption;
    final minutes = line.next.first.difference(now).inMinutes;
    return _Row(
      icon: Icons.directions_bus_outlined,
      tone: disruption == null ? AppTagTone.info : AppTagTone.warning,
      title: 'Autocarro ${line.line}',
      disrupted: disruption != null,
      detail: disruption == null
          ? '${line.stopName} · para ${line.headsign} · $times'
          : '$disruption · próximo às ${formatTime(line.next.first)}',
      trailing: minutes < 1 ? 'agora' : 'em $minutes min',
    );
  }
}

/// A disruption the operator reports for a stop near the venue.
class _DisruptionRow extends StatelessWidget {
  const _DisruptionRow({required this.title});

  final String title;

  @override
  Widget build(BuildContext context) {
    return _Row(
      icon: Icons.warning_amber_rounded,
      tone: AppTagTone.warning,
      title: 'Paragem perto do recinto',
      disrupted: true,
      detail: title,
    );
  }
}

/// "A pé · 2,6 km · 35 min".
class _RouteRow extends StatelessWidget {
  const _RouteRow({
    required this.icon,
    required this.title,
    required this.estimate,
  });

  final IconData icon;
  final String title;
  final RouteEstimate estimate;

  @override
  Widget build(BuildContext context) {
    final minutes = (estimate.duration.inSeconds / 60).ceil();
    return _Row(
      icon: icon,
      tone: AppTagTone.neutral,
      title: title,
      detail: formatDistance(estimate.distanceMeters / 1000),
      trailing: '$minutes min',
    );
  }
}

class _Row extends StatelessWidget {
  const _Row({
    required this.icon,
    required this.tone,
    required this.title,
    required this.detail,
    this.trailing,
    this.disrupted = false,
  });

  final IconData icon;
  final AppTagTone tone;
  final String title;
  final String detail;
  final String? trailing;
  final bool disrupted;

  @override
  Widget build(BuildContext context) {
    return Row(
      spacing: AppSpacing.md,
      children: [
        AppIconBadge(icon: icon, iconSize: 20, tone: tone),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            spacing: 3,
            children: [
              Wrap(
                spacing: AppSpacing.xs,
                runSpacing: AppSpacing.xxs,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  Text(title, style: AppTextStyles.bodyStrong),
                  if (disrupted)
                    const AppTag(
                      label: 'Perturbação',
                      tone: AppTagTone.warning,
                      icon: Icons.warning_amber_rounded,
                    ),
                ],
              ),
              Text(
                detail,
                style: AppTextStyles.caption.copyWith(
                  height: 1.35,
                  color: disrupted ? AppColors.warning : null,
                ),
              ),
            ],
          ),
        ),
        if (trailing != null) Text(trailing!, style: AppTextStyles.bodyLarge),
      ],
    );
  }
}
