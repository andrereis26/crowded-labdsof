import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_motion.dart';
import '../theme/app_spacing.dart';
import '../theme/app_text_styles.dart';
import 'app_pressable.dart';

/// Filter chip: dark when selected, white with a border otherwise
/// (notification filters in P8).
class AppChip extends StatelessWidget {
  const AppChip({
    super.key,
    required this.label,
    required this.selected,
    required this.onTap,
  });

  final String label;
  final bool selected;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    const radius = BorderRadius.all(AppRadii.pill);
    final duration = AppMotion.of(context, AppMotion.fast);
    return Semantics(
      button: true,
      selected: selected,
      child: AppPressable(
        enabled: onTap != null,
        scale: 0.96,
        child: AnimatedContainer(
          duration: duration,
          curve: AppMotion.curve,
          decoration: BoxDecoration(
            color: selected ? AppColors.ink : AppColors.surface,
            borderRadius: radius,
            border: Border.all(
              color: selected ? AppColors.ink : AppColors.border,
            ),
          ),
          child: Material(
            type: MaterialType.transparency,
            child: InkWell(
              onTap: onTap,
              borderRadius: radius,
              child: Padding(
                padding: const EdgeInsets.symmetric(
                  horizontal: AppSpacing.lg,
                  // The border adds the seventh pixel.
                  vertical: 6,
                ),
                child: AnimatedDefaultTextStyle(
                  duration: duration,
                  curve: AppMotion.curve,
                  style: AppTextStyles.label.copyWith(
                    color: selected ? Colors.white : AppColors.ink,
                    fontWeight: selected ? FontWeight.w600 : FontWeight.w500,
                  ),
                  child: Text(label),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
