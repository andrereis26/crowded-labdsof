import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';

import '../../data/app_store.dart';
import '../../data/models.dart';
import '../../ui/ui.dart';
import '../shared/notification_settings.dart';
import '../shared/shell.dart';
import 'account_layout.dart';

/// C2 · Preferências de notificações: each type for every event, and the
/// events with their own choices.
class NotificationPreferencesScreen extends StatefulWidget {
  const NotificationPreferencesScreen({super.key});

  @override
  State<NotificationPreferencesScreen> createState() =>
      _NotificationPreferencesScreenState();
}

class _NotificationPreferencesScreenState
    extends State<NotificationPreferencesScreen> {
  @override
  void initState() {
    super.initState();
    // Opened directly, the events for "Por evento" are not loaded yet. Both
    // loads notify the store, so they start after the first frame.
    final store = AppStore.read(context);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      store
        ..refreshNotificationSettings()
        ..refreshConnections();
    });
  }

  @override
  Widget build(BuildContext context) {
    final store = AppStore.of(context);
    final settings = store.notificationSettings;
    Widget tile((NotificationKind, String, String) row) {
      final (kind, title, subtitle) = row;
      return PreferenceSwitchTile(
        title: title,
        subtitle: subtitle,
        value: settings.isOn(kind),
        onChanged: (enabled) =>
            changeNotificationSetting(context, kind, enabled: enabled),
      );
    }

    final children = <Widget>[
      PreferencePanel(
        overline: 'PARA TODOS OS EVENTOS',
        children: [
          for (final row in notificationSettingRows.take(4)) tile(row),
        ],
      ),
      PreferencePanel(
        children: [
          for (final row in notificationSettingRows.skip(4)) tile(row),
        ],
      ),
      if (store.connectedEvents.isNotEmpty)
        PreferencePanel(
          overline: 'POR EVENTO',
          children: [
            for (final event in store.connectedEvents)
              InkWell(
                onTap: () => showEventNotificationSettings(context, event),
                child: Padding(
                  padding: const EdgeInsets.symmetric(vertical: AppSpacing.md),
                  child: Row(
                    spacing: 10,
                    children: [
                      Expanded(
                        flex: 3,
                        child: Text(
                          event.name,
                          style: AppTextStyles.body.copyWith(
                            fontWeight: FontWeight.w500,
                          ),
                        ),
                      ),
                      Expanded(
                        flex: 2,
                        child: Text(
                          eventNotificationSummary(settings, event.id),
                          textAlign: TextAlign.end,
                          style: AppTextStyles.footnote,
                        ),
                      ),
                      const Icon(
                        Icons.chevron_right,
                        size: 18,
                        color: AppColors.inkSecondary,
                      ),
                    ],
                  ),
                ),
              ),
          ],
        ),
      // Browsers get no push notifications (ADR 0010).
      if (kIsWeb)
        Container(
          padding: const EdgeInsets.symmetric(
            horizontal: AppSpacing.lg,
            vertical: AppSpacing.md,
          ),
          decoration: const BoxDecoration(
            color: AppColors.primarySoft,
            borderRadius: BorderRadius.all(AppRadii.button),
          ),
          child: Row(
            spacing: 10,
            children: [
              const Icon(Icons.smartphone, size: 18, color: AppColors.primary),
              Expanded(
                child: Text(
                  'No browser, só recebes notificações com o site aberto. '
                  'Instala a app para as receberes sempre.',
                  style: AppTextStyles.label.copyWith(
                    color: AppColors.primary,
                    fontWeight: FontWeight.w500,
                  ),
                ),
              ),
            ],
          ),
        ),
    ];

    return AppPage(
      title: 'Notificações',
      leadingLabel: 'Conta',
      section: Sections.account,
      desktopBody: AccountDesktopFrame(
        section: AccountSection.notifications,
        title: 'Notificações',
        children: children,
      ),
      children: children,
    );
  }
}
