import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:latlong2/latlong.dart';

import '../../data/app_store.dart';
import '../../ui/ui.dart';

/// Tiles that fail before the map counts as unavailable.
const _failedTilesLimit = 4;

/// Map of the venue (P18) from OpenStreetMap's tiles, with the participant's
/// position and the route when they agreed to share it.
class VenueMap extends StatefulWidget {
  const VenueMap({
    super.key,
    required this.venue,
    required this.venueLabel,
    required this.onUnavailable,
    this.origin,
    this.originLabel,
    this.path = const [],
    this.height = 230,
    this.radius = AppRadii.card,
  });

  final LatLng venue;

  /// The venue's name, on its marker.
  final String venueLabel;

  /// Where the participant is; null until they allow it.
  final LatLng? origin;

  /// "Estás aqui"; only the icon when null.
  final String? originLabel;

  /// The route from [origin] to [venue].
  final List<LatLng> path;
  final double height;
  final Radius radius;

  /// Called once, when the tiles keep failing: the page then shows the
  /// address instead.
  final VoidCallback onUnavailable;

  @override
  State<VenueMap> createState() => _VenueMapState();
}

class _VenueMapState extends State<VenueMap> {
  int _failedTiles = 0;

  /// The centre and the whole zoom that show the venue, the participant and
  /// the route in a map of [size].
  (LatLng, double) _view(Size size) {
    final points = [widget.venue, ?widget.origin, ...widget.path];
    if (points.length == 1) return (widget.venue, 16);
    double x(double lon, double zoom) =>
        (lon + 180) / 360 * 256 * math.pow(2, zoom);
    double y(double lat, double zoom) {
      final r = lat * math.pi / 180;
      return (1 - math.log(math.tan(r) + 1 / math.cos(r)) / math.pi) /
          2 *
          256 *
          math.pow(2, zoom);
    }

    final lons = points.map((p) => p.longitude);
    final lats = points.map((p) => p.latitude);
    const padding = 56;
    var zoom = 17;
    while (zoom > 1) {
      final width =
          x(lons.reduce(math.max), zoom.toDouble()) -
          x(lons.reduce(math.min), zoom.toDouble());
      final height =
          y(lats.reduce(math.min), zoom.toDouble()) -
          y(lats.reduce(math.max), zoom.toDouble());
      if (width <= size.width - 2 * padding &&
          height <= size.height - 2 * padding) {
        break;
      }
      zoom--;
    }
    final centreX =
        (x(lons.reduce(math.max), 0) + x(lons.reduce(math.min), 0)) / 2 / 256;
    final centreY =
        (y(lats.reduce(math.max), 0) + y(lats.reduce(math.min), 0)) / 2 / 256;
    return (
      LatLng(
        math.atan(_sinh(math.pi * (1 - 2 * centreY))) * 180 / math.pi,
        centreX * 360 - 180,
      ),
      zoom.toDouble(),
    );
  }

  static double _sinh(double v) => (math.exp(v) - math.exp(-v)) / 2;

  void _tileFailed(TileImage tile, Object error, StackTrace? stackTrace) {
    if (++_failedTiles == _failedTilesLimit) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) widget.onUnavailable();
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final store = AppStore.read(context);
    final origin = widget.origin;
    return Semantics(
      label: origin == null
          ? 'Mapa com o local: ${widget.venueLabel}'
          : 'Mapa com o local: ${widget.venueLabel}, e o caminho desde a tua '
                'localização',
      container: true,
      child: ClipRRect(
        borderRadius: BorderRadius.all(widget.radius),
        child: SizedBox(
          height: widget.height,
          child: LayoutBuilder(
            builder: (context, constraints) {
              final (centre, zoom) = _view(constraints.biggest);
              return Stack(
                children: [
                  Positioned.fill(
                    child: ExcludeSemantics(
                      // A new map when the route arrives, so it opens on it.
                      child: FlutterMap(
                        key: ValueKey(origin),
                        options: MapOptions(
                          initialCenter: centre,
                          initialZoom: zoom,
                          // No drag: the map sits inside a page that scrolls.
                          interactionOptions: const InteractionOptions(
                            flags:
                                InteractiveFlag.pinchZoom |
                                InteractiveFlag.doubleTapZoom,
                          ),
                        ),
                        children: [
                          TileLayer(
                            urlTemplate: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
                            userAgentPackageName: 'pt.crowded.participant',
                            tileProvider: store.mapTiles,
                            // Without the fade, a tile shows as soon as it loads.
                            tileDisplay: const TileDisplay.instantaneous(),
                            errorTileCallback: _tileFailed,
                          ),
                          if (widget.path.length > 1)
                            PolylineLayer(
                              polylines: [
                                Polyline(
                                  points: widget.path,
                                  strokeWidth: 6,
                                  color: AppColors.primary,
                                  strokeCap: StrokeCap.round,
                                  strokeJoin: StrokeJoin.round,
                                ),
                              ],
                            ),
                          MarkerLayer(
                            markers: [
                              _marker(
                                widget.venue,
                                label: widget.venueLabel,
                                icon: Icons.location_on_outlined,
                                iconBackground: AppColors.primary,
                                dark: true,
                              ),
                              if (origin != null)
                                _marker(
                                  origin,
                                  label: widget.originLabel,
                                  icon: Icons.my_location,
                                  iconBackground: AppColors.mapOrigin,
                                ),
                            ],
                          ),
                        ],
                      ),
                    ),
                  ),
                  Positioned(
                    right: 0,
                    bottom: 0,
                    child: _Attribution(onTap: store.openUrl),
                  ),
                ],
              );
            },
          ),
        ),
      ),
    );
  }

  /// A pill with a round icon whose centre sits on [point].
  Marker _marker(
    LatLng point, {
    required IconData icon,
    required Color iconBackground,
    String? label,
    bool dark = false,
  }) {
    // The pill's width follows its text; the box only has to be wide enough.
    final width = 36.0 + (label?.length ?? 0) * 8;
    return Marker(
      point: point,
      width: width,
      height: 32,
      // Puts the centre of the icon, 16 px from the left, on the point.
      alignment: Alignment(1 - 32 / width, 0),
      child: Align(
        alignment: Alignment.centerLeft,
        child: _Pill(
          icon: icon,
          iconBackground: iconBackground,
          label: label,
          dark: dark,
        ),
      ),
    );
  }
}

class _Pill extends StatelessWidget {
  const _Pill({
    required this.icon,
    required this.iconBackground,
    this.label,
    this.dark = false,
  });

  final IconData icon;
  final Color iconBackground;
  final String? label;
  final bool dark;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: EdgeInsets.fromLTRB(5, 5, label == null ? 5 : 10, 5),
      decoration: BoxDecoration(
        color: dark ? AppColors.ink : AppColors.surface,
        borderRadius: const BorderRadius.all(AppRadii.pill),
        boxShadow: const [
          BoxShadow(
            color: Color(0x33000000),
            blurRadius: 6,
            offset: Offset(0, 2),
          ),
        ],
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        spacing: AppSpacing.xs,
        children: [
          Container(
            padding: const EdgeInsets.all(4),
            decoration: BoxDecoration(
              color: iconBackground,
              shape: BoxShape.circle,
            ),
            child: Icon(icon, size: 14, color: Colors.white),
          ),
          if (label != null)
            Flexible(
              child: Text(
                label!,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: AppTextStyles.tag.copyWith(
                  fontSize: 12,
                  color: dark ? Colors.white : AppColors.ink,
                ),
              ),
            ),
        ],
      ),
    );
  }
}

/// The credit OpenStreetMap's licence asks for, always visible.
class _Attribution extends StatelessWidget {
  const _Attribution({required this.onTap});

  final Future<bool> Function(Uri url) onTap;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      link: true,
      label: '© OpenStreetMap, autores do mapa',
      child: Material(
        color: const Color(0xCCFFFFFF),
        child: InkWell(
          onTap: () =>
              onTap(Uri.parse('https://www.openstreetmap.org/copyright')),
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 3),
            child: ExcludeSemantics(
              child: Text(
                '© OpenStreetMap',
                style: AppTextStyles.source.copyWith(
                  fontSize: 11,
                  color: AppColors.ink,
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
