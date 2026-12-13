import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../data/app_store.dart';
import '../../data/models.dart';
import '../../ui/ui.dart';
import '../event/location_request_sheet.dart';
import '../shared/shell.dart';
import 'report_result_screen.dart';
import 'report_screen.dart';

enum _AwayChoice { retry, lostAndFound }

/// Report flow from the event page: location (P10, asked once), then the
/// form (P11) and its result (P12). Pages on mobile, dialogs on desktop.
Future<void> startReport(
  BuildContext context,
  Event event, {
  ReportCategory? category,
}) async {
  final store = AppStore.read(context);
  final core = store.sendsToCore(event);
  if (core) {
    // The list of events has neither the venue's position nor its queue
    // points; the event's page does.
    await store.refreshEvent(event.id);
    if (!context.mounted) return;
    event = store.eventById(event.id) ?? event;
    if ((category?.needsPresence ?? true) &&
        store.syncOf(event.id)?.failure != null &&
        event.location == null) {
      showMessage(
        context,
        'Não foi possível abrir o reporte. Verifica a ligação e tenta de novo.',
      );
      return;
    }
  }
  // Lost items need no location.
  if (category?.needsPresence ?? true) {
    if (!store.locationAllowed) {
      final allowed = await showLocationRequest(context, event.name);
      if (!context.mounted) return;
      if (allowed) {
        store.allowLocation();
      } else if (!core) {
        return;
      }
    }
    if (core && store.locationAllowed) {
      await store.locate();
      if (!context.mounted) return;
    }
  }

  final near = store.isNearVenue(event);
  // Without permission the form opens for lost items only.
  final blocked =
      !near && store.locationAllowed && (category?.needsPresence ?? true);

  if (!isDesktopLayout(context)) {
    if (blocked) {
      context.push('/event/${event.id}/report-result?status=away');
    } else {
      final query = category == null ? '' : '?category=${category.name}';
      context.push('/event/${event.id}/report$query');
    }
    return;
  }

  if (blocked) {
    final choice = await showAppDialog<_AwayChoice>(
      context: context,
      builder: (context) => AppDialog(
        width: 500,
        child: ReportAwayView(
          event: event,
          desktop: true,
          onBack: () => Navigator.pop(context),
          onRetry: () => Navigator.pop(context, _AwayChoice.retry),
          onLostAndFound: () =>
              Navigator.pop(context, _AwayChoice.lostAndFound),
        ),
      ),
    );
    if (!context.mounted) return;
    return switch (choice) {
      _AwayChoice.retry => startReport(context, event, category: category),
      _AwayChoice.lostAndFound => startReport(
        context,
        event,
        category: ReportCategory.lostAndFound,
      ),
      null => null,
    };
  }

  final report = await showAppDialog<ParticipantReport>(
    context: context,
    builder: (context) => AppDialog(
      title: 'Reportar algo',
      width: 760,
      onClose: () => Navigator.pop(context),
      child: ReportForm(
        event: event,
        initialCategory: category,
        desktop: true,
        onSent: (report) => Navigator.pop(context, report),
        onCancel: () => Navigator.pop(context),
      ),
    ),
  );
  if (report == null || !context.mounted) return;
  await showAppDialog<void>(
    context: context,
    builder: (context) => AppDialog(
      width: 500,
      child: ReportSentView(
        event: event,
        report: report,
        onDone: () => Navigator.pop(context),
      ),
    ),
  );
}
