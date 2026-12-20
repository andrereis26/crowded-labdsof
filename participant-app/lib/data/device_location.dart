import 'package:geolocator/geolocator.dart';
import 'package:latlong2/latlong.dart';

/// The participant's position, read once when they ask for the way to the
/// venue, report something or answer a confirmation there. It is never
/// stored and never followed.
abstract interface class DeviceLocation {
  /// The position rounded to about a hundred metres, the only one the app
  /// uses; null when the device has no location, the system refused it, or it
  /// took too long.
  Future<LatLng?> approximate();
}

/// The device's location through the system's permission dialog.
class GeolocatorLocation implements DeviceLocation {
  const GeolocatorLocation({this.timeout = const Duration(seconds: 10)});

  final Duration timeout;

  @override
  Future<LatLng?> approximate() async {
    final here = await _read();
    return here == null
        ? null
        : LatLng(_round(here.latitude), _round(here.longitude));
  }

  Future<LatLng?> _read() async {
    try {
      if (!await Geolocator.isLocationServiceEnabled()) return null;
      var permission = await Geolocator.checkPermission();
      if (permission == LocationPermission.denied) {
        permission = await Geolocator.requestPermission();
      }
      if (permission == LocationPermission.denied ||
          permission == LocationPermission.deniedForever) {
        return null;
      }
      final position = await Geolocator.getCurrentPosition(
        locationSettings: LocationSettings(
          accuracy: LocationAccuracy.low,
          timeLimit: timeout,
        ),
      );
      return LatLng(position.latitude, position.longitude);
    } on Object {
      return null;
    }
  }

  // Three decimals are about 110 m.
  static double _round(double degrees) =>
      (degrees * 1000).roundToDouble() / 1000;
}
