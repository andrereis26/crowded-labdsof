import 'package:flutter/widgets.dart';

/// Motion tokens: short durations and a decelerating curve, shared by the
/// components so state changes feel the same everywhere.
abstract final class AppMotion {
  /// Press feedback and colour changes of small controls.
  static const fast = Duration(milliseconds: 120);

  /// Routine state changes (selected chip, crowd level, confidence).
  static const base = Duration(milliseconds: 240);

  /// Bars that move to a new value.
  static const slow = Duration(milliseconds: 450);

  static const curve = Curves.easeOutQuint;

  /// [duration], or none when the system asks to reduce animations.
  static Duration of(BuildContext context, Duration duration) =>
      MediaQuery.maybeDisableAnimationsOf(context) ?? false
      ? Duration.zero
      : duration;
}
