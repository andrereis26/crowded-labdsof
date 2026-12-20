import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_spacing.dart';
import '../theme/app_text_styles.dart';

enum AlertBannerKind {
  organizationAlert(
    'ALERTA DA ORGANIZAÇÃO',
    Icons.warning_amber_rounded,
    AppColors.warningSoft,
    AppColors.warningBorder,
    AppColors.warning,
  ),
  officialChange(
    'ALTERAÇÃO OFICIAL',
    Icons.calendar_today_outlined,
    AppColors.warningSoft,
    AppColors.warningBorder,
    AppColors.warning,
  ),

  /// IPMA warnings for the event's district. Yellow only shows on
  /// the event page; orange and red are also notified.
  weatherYellow(
    'AVISO AMARELO · IPMA',
    Icons.warning_amber_rounded,
    AppColors.warningSoft,
    AppColors.warningBorder,
    AppColors.warning,
  ),
  weatherOrange(
    'AVISO LARANJA · IPMA',
    Icons.warning_amber_rounded,
    AppColors.orangeSoft,
    AppColors.orangeBorder,
    AppColors.orange,
  ),

  /// Red warnings are critical.
  weatherRed(
    'CRÍTICO · AVISO VERMELHO · IPMA',
    Icons.warning_amber_rounded,
    AppColors.dangerSoft,
    AppColors.dangerBorder,
    AppColors.danger,
  ),

  /// Red, only for people's safety.
  urgent(
    'URGENTE',
    Icons.campaign_outlined,
    AppColors.dangerSoft,
    AppColors.dangerBorder,
    AppColors.danger,
  );

  const AlertBannerKind(
    this.label,
    this.icon,
    this.background,
    this.border,
    this.foreground,
  );

  final String label;
  final IconData icon;
  final Color background;
  final Color border;
  final Color foreground;
}

/// Alert or official change banner: icon, label, message and origin.
///
/// Long text is cut to a few lines so several alerts fit on a screen; a
/// banner without its own [onTap] then expands and collapses when tapped.
class AlertBanner extends StatefulWidget {
  const AlertBanner({
    super.key,
    required this.kind,
    required this.message,
    required this.origin,
    this.detail,
    this.onTap,
  });

  final AlertBannerKind kind;

  /// The highlight, read first.
  final String message;

  /// Who published it and when, e.g. built with `formatSource`.
  final String origin;

  /// Longer explanation under the highlight, such as an IPMA warning's text.
  final String? detail;

  /// Opens the alert's own page; such a banner never expands.
  final VoidCallback? onTap;

  static const collapsedMessageLines = 2;
  static const collapsedDetailLines = 2;

  @override
  State<AlertBanner> createState() => _AlertBannerState();
}

class _AlertBannerState extends State<AlertBanner> {
  var _expanded = false;

  @override
  Widget build(BuildContext context) {
    const radius = BorderRadius.all(AppRadii.panel);
    final kind = widget.kind;
    final detailStyle = AppTextStyles.body.copyWith(color: AppColors.ink);
    return LayoutBuilder(
      builder: (context, constraints) {
        final textWidth =
            constraints.maxWidth - 2 * AppSpacing.lg - 22 - AppSpacing.md;
        final scaler = MediaQuery.textScalerOf(context);
        final detail = widget.detail;
        final expandable =
            widget.onTap == null &&
            (_overflows(
                  widget.message,
                  AppTextStyles.bodyStrong,
                  AlertBanner.collapsedMessageLines,
                  textWidth,
                  scaler,
                ) ||
                (detail != null &&
                    _overflows(
                      detail,
                      detailStyle,
                      AlertBanner.collapsedDetailLines,
                      textWidth,
                      scaler,
                    )));
        final open = expandable && _expanded;
        final cut = !open;
        return Semantics(
          liveRegion: kind == AlertBannerKind.urgent,
          container: true,
          expanded: expandable ? _expanded : null,
          onTapHint: expandable ? (_expanded ? 'Ver menos' : 'Ver mais') : null,
          child: Material(
            color: kind.background,
            shape: RoundedRectangleBorder(
              borderRadius: radius,
              side: BorderSide(color: kind.border),
            ),
            child: InkWell(
              onTap:
                  widget.onTap ??
                  (expandable
                      ? () => setState(() => _expanded = !_expanded)
                      : null),
              borderRadius: radius,
              child: Padding(
                padding: const EdgeInsets.symmetric(
                  horizontal: AppSpacing.lg,
                  vertical: AppSpacing.md,
                ),
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Icon(kind.icon, size: 22, color: kind.foreground),
                    const SizedBox(width: AppSpacing.md),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        mainAxisSize: MainAxisSize.min,
                        spacing: 3,
                        children: [
                          Text(
                            kind.label,
                            style: AppTextStyles.overline.copyWith(
                              color: kind.foreground,
                              letterSpacing: 0.44,
                            ),
                          ),
                          Text(
                            widget.message,
                            style: AppTextStyles.bodyStrong,
                            maxLines: cut
                                ? AlertBanner.collapsedMessageLines
                                : null,
                            overflow: cut ? TextOverflow.ellipsis : null,
                          ),
                          if (detail != null)
                            Text(
                              detail,
                              style: detailStyle,
                              maxLines: cut
                                  ? AlertBanner.collapsedDetailLines
                                  : null,
                              overflow: cut ? TextOverflow.ellipsis : null,
                            ),
                          Text(
                            widget.origin,
                            style: AppTextStyles.source.copyWith(
                              color: kind.foreground,
                            ),
                          ),
                          if (expandable)
                            ExcludeSemantics(
                              child: Padding(
                                padding: const EdgeInsets.only(
                                  top: AppSpacing.xxs,
                                ),
                                child: Row(
                                  mainAxisSize: MainAxisSize.min,
                                  spacing: AppSpacing.xxs,
                                  children: [
                                    Text(
                                      _expanded ? 'Ver menos' : 'Ver mais',
                                      style: AppTextStyles.label.copyWith(
                                        color: kind.foreground,
                                        fontWeight: FontWeight.w600,
                                      ),
                                    ),
                                    Icon(
                                      _expanded
                                          ? Icons.expand_less
                                          : Icons.expand_more,
                                      size: 18,
                                      color: kind.foreground,
                                    ),
                                  ],
                                ),
                              ),
                            ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        );
      },
    );
  }

  static bool _overflows(
    String text,
    TextStyle style,
    int maxLines,
    double maxWidth,
    TextScaler scaler,
  ) {
    if (maxWidth <= 0) return false;
    final painter = TextPainter(
      text: TextSpan(text: text, style: style),
      maxLines: maxLines,
      textDirection: TextDirection.ltr,
      textScaler: scaler,
    )..layout(maxWidth: maxWidth);
    final overflows = painter.didExceedMaxLines;
    painter.dispose();
    return overflows;
  }
}

/// Notice that always accompanies participant estimates.
class EstimateNotice extends StatelessWidget {
  const EstimateNotice({
    super.key,
    this.title = 'Estimativas de participantes',
    this.message =
        'Reportes de quem está no recinto, confirmados por outros '
        'participantes. Podem não refletir a realidade.',
  });

  final String title;
  final String message;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.symmetric(
        horizontal: AppSpacing.lg,
        vertical: AppSpacing.md,
      ),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: const BorderRadius.all(AppRadii.panel),
        border: Border.all(color: AppColors.border),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Icon(
            Icons.info_outline,
            size: 20,
            color: AppColors.inkSecondary,
          ),
          const SizedBox(width: 10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              spacing: 2,
              children: [
                Text(title, style: AppTextStyles.subhead),
                Text(message, style: AppTextStyles.caption),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
