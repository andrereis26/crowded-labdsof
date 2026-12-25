import 'package:flutter/material.dart';

import '../theme/app_colors.dart';

/// Draws a ring around whatever has the keyboard focus, over the whole app.
/// Material only darkens the focused control a little, which cannot be seen on
/// dark buttons and cards. The ring is white and blue, so one of them stands
/// out on any background. Text fields already show their own border.
class AppFocusRing extends StatefulWidget {
  const AppFocusRing({super.key, required this.child});

  final Widget child;

  @override
  State<AppFocusRing> createState() => _AppFocusRingState();
}

class _AppFocusRingState extends State<AppFocusRing> {
  Rect? _focused;

  @override
  void initState() {
    super.initState();
    FocusManager.instance.addListener(_changed);
    FocusManager.instance.addHighlightModeListener(_modeChanged);
    WidgetsBinding.instance.addPostFrameCallback(_follow);
  }

  @override
  void dispose() {
    FocusManager.instance.removeListener(_changed);
    FocusManager.instance.removeHighlightModeListener(_modeChanged);
    super.dispose();
  }

  void _modeChanged(FocusHighlightMode mode) => _changed();

  void _changed() => WidgetsBinding.instance.ensureVisualUpdate();

  /// After every frame, so the ring follows scrolling and page transitions.
  void _follow(Duration _) {
    if (!mounted) return;
    final focused = _find();
    if (focused != _focused) setState(() => _focused = focused);
    WidgetsBinding.instance.addPostFrameCallback(_follow);
  }

  /// Where the focused control is; null when there is none to show.
  Rect? _find() {
    final manager = FocusManager.instance;
    final node = manager.primaryFocus;
    final context = node?.context;
    if (manager.highlightMode != FocusHighlightMode.traditional ||
        node == null ||
        node is FocusScopeNode ||
        context == null ||
        !context.mounted ||
        context.findAncestorWidgetOfExactType<EditableText>() != null) {
      return null;
    }
    final box = context.findRenderObject();
    return box is RenderBox && box.attached && box.hasSize ? node.rect : null;
  }

  @override
  Widget build(BuildContext context) {
    final focused = _focused;
    return Stack(
      textDirection: TextDirection.ltr,
      fit: StackFit.passthrough,
      children: [
        widget.child,
        if (focused != null)
          Positioned.fromRect(
            rect: focused.inflate(2),
            child: IgnorePointer(
              child: DecoratedBox(
                decoration: BoxDecoration(
                  border: Border.all(color: AppColors.surface, width: 4),
                  borderRadius: const BorderRadius.all(Radius.circular(8)),
                ),
                child: DecoratedBox(
                  decoration: BoxDecoration(
                    border: Border.all(color: AppColors.primary, width: 2),
                    borderRadius: const BorderRadius.all(Radius.circular(8)),
                  ),
                ),
              ),
            ),
          ),
      ],
    );
  }
}
