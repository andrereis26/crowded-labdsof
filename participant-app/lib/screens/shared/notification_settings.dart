import 'package:flutter/material.dart';

import '../../data/app_store.dart';
import '../../data/models.dart';
import '../../ui/ui.dart';
import '../account/account_layout.dart';
import 'shell.dart';

/// The types in the notification settings (C2), in the order shown, with
/// what each one covers.
const notificationSettingRows = [
  (
    NotificationKind.officialChange,
    'Alterações oficiais',
    'Cancelamentos, adiamentos, novo local.',
  ),
  (
    NotificationKind.alert,
    'Alertas da organização',
    'Portas fechadas, mudanças no recinto.',
  ),
  (
    NotificationKind.weather,
    'Avisos meteorológicos',
    'Laranja e vermelho do IPMA, no distrito do evento.',
  ),
  (
    NotificationKind.recognition,
    'Reconhecimentos',
    'Quando um reporte teu ajuda a organização.',
  ),
  (
    NotificationKind.request,
    'Inquéritos da organização',
    'Perguntas e sondagens sobre o evento.',
  ),
  (
    NotificationKind.confirmation,
    'Pedidos de confirmação',
    'Só perto do recinto · até 3 por hora.',
  ),
  (
    NotificationKind.reportStatus,
    'Atualizações dos reportes',
    'Quando a organização trata um reporte teu.',
  ),
];

/// What the participant receives from [eventId]: "Tudo", "Nada", "Só
/// alterações oficiais", "Predefinição" when it follows the settings for all
/// events, or "Personalizado" when it has choices of its own.
String eventNotificationSummary(NotificationSettings settings, String eventId) {
  final on = {
    for (final kind in NotificationKind.values)
      if (settings.isOnFor(eventId, kind)) kind,
  };
  if (on.length == NotificationKind.values.length) return 'Tudo';
  if (on.isEmpty) return 'Nada';
  if (on.length == 1 && on.contains(NotificationKind.officialChange)) {
    return 'Só alterações oficiais';
  }
  final own = settings.perEvent[eventId];
  return own == null || own.isEmpty ? 'Predefinição' : 'Personalizado';
}

/// Turns [kind] on or off, for every event or with [eventId] for that event.
/// Turning off official changes or operational alerts applies only once the
/// participant confirms it.
Future<void> changeNotificationSetting(
  BuildContext context,
  NotificationKind kind, {
  required bool enabled,
  String? eventId,
}) async {
  final store = AppStore.read(context);
  if (!enabled && kind.critical) {
    final confirmed = await _confirmTurningOff(context, kind);
    if (confirmed != true || !context.mounted) return;
  }
  final error = await store.changeNotificationSetting(
    kind,
    enabled: enabled,
    eventId: eventId,
  );
  if (error != null && context.mounted) showMessage(context, error);
}

Future<bool?> _confirmTurningOff(BuildContext context, NotificationKind kind) {
  final what = kind == NotificationKind.officialChange
      ? 'alterações oficiais'
      : 'alertas da organização';
  final title = 'Desligar $what?';
  const message =
      'Podes perder cancelamentos ou instruções de segurança. Continuas a '
      'vê-los em Os meus eventos e na página do evento.';
  Widget actions(BuildContext context) => Column(
    crossAxisAlignment: CrossAxisAlignment.stretch,
    spacing: AppSpacing.md,
    children: [
      AppButton.danger(
        label: 'Desligar',
        onPressed: () => Navigator.pop(context, true),
      ),
      AppButton.secondary(
        label: 'Cancelar',
        onPressed: () => Navigator.pop(context, false),
      ),
    ],
  );
  if (isDesktopLayout(context)) {
    return showAppDialog<bool>(
      context: context,
      builder: (context) => AppDialog(
        title: title,
        onClose: () => Navigator.pop(context, false),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          spacing: AppSpacing.xl,
          children: [
            Text(message, style: AppTextStyles.bodySecondary),
            actions(context),
          ],
        ),
      ),
    );
  }
  return showAppBottomSheet<bool>(
    context: context,
    builder: (context) => Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      mainAxisSize: MainAxisSize.min,
      spacing: AppSpacing.md,
      children: [
        Text(title, style: AppTextStyles.sheetTitle),
        Text(message, style: AppTextStyles.bodySecondary),
        actions(context),
      ],
    ),
  );
}

/// Every type for [event], each starting from the overall setting until the
/// participant changes it here.
Future<void> showEventNotificationSettings(BuildContext context, Event event) {
  final store = AppStore.read(context);
  Widget switches(BuildContext context) => ListenableBuilder(
    listenable: store,
    builder: (context, _) => PreferencePanel(
      children: [
        for (final (kind, title, subtitle) in notificationSettingRows)
          PreferenceSwitchTile(
            title: title,
            subtitle: subtitle,
            value: store.notificationSettings.isOnFor(event.id, kind),
            onChanged: (enabled) => changeNotificationSetting(
              context,
              kind,
              enabled: enabled,
              eventId: event.id,
            ),
          ),
      ],
    ),
  );
  const intro = 'Por omissão, seguem as tuas definições para todos os eventos.';
  if (isDesktopLayout(context)) {
    return showAppDialog<void>(
      context: context,
      builder: (context) => AppDialog(
        title: event.name,
        onClose: () => Navigator.pop(context),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          spacing: AppSpacing.md,
          children: [
            Text(intro, style: AppTextStyles.bodySecondary),
            switches(context),
          ],
        ),
      ),
    );
  }
  return showAppBottomSheet<void>(
    context: context,
    builder: (context) => Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      mainAxisSize: MainAxisSize.min,
      spacing: AppSpacing.md,
      children: [
        Text(event.name, style: AppTextStyles.sheetTitle),
        Text(intro, style: AppTextStyles.bodySecondary),
        switches(context),
      ],
    ),
  );
}
