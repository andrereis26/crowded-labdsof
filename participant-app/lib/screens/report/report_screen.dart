import 'dart:async';

import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../data/app_store.dart';
import '../../data/models.dart';
import '../../data/report_photo.dart';
import '../../data/reports_api.dart';
import '../../ui/ui.dart';
import '../../utils/pt_format.dart';
import '../shared/event_context_row.dart';
import '../shared/shell.dart';

/// Places offered when the event has no list of its own.
const _fallbackPlaces = [
  VenuePlace('Entrada', 'na'),
  VenuePlace('Bar', 'no'),
  VenuePlace('WC', 'nos'),
  VenuePlace('Palco', 'no'),
];

/// P11 · Reportar — evento, categoria e detalhes (mobile page). On desktop
/// the same form opens in a dialog (see `startReport`). The event in
/// progress is chosen by default; other events of the day are in the
/// "Evento" selector.
class ReportScreen extends StatelessWidget {
  const ReportScreen({super.key, required this.eventId, this.category});

  final String eventId;
  final ReportCategory? category;

  @override
  Widget build(BuildContext context) {
    final store = AppStore.of(context);
    final event = store.eventById(eventId);
    if (event == null) {
      return AppPage(
        children: [
          AppErrorState(
            message: 'Não encontrámos este evento',
            retryLabel: 'Voltar aos meus eventos',
            onRetry: () => context.go('/events'),
          ),
        ],
      );
    }
    return AppPage(
      title: 'Reportar algo',
      leadingLabel: 'Cancelar',
      showBackChevron: false,
      children: [
        ReportForm(
          event: event,
          initialCategory: category,
          onSent: (report) => context.pushReplacement(
            '/event/${report.eventId}/report-result?status=sent',
          ),
          onCancel: () => AppPage.goBack(context),
        ),
      ],
    );
  }
}

/// Category, details, description and photo of a report. Sends it with
/// [AppStore.sendReport] and hands the result to [onSent].
class ReportForm extends StatefulWidget {
  const ReportForm({
    super.key,
    required this.event,
    required this.onSent,
    required this.onCancel,
    this.initialCategory,
    this.desktop = false,
  });

  final Event event;
  final ReportCategory? initialCategory;
  final ValueChanged<ParticipantReport> onSent;
  final VoidCallback onCancel;

  /// Five categories in a row and fields in two columns (dialog).
  final bool desktop;

  @override
  State<ReportForm> createState() => _ReportFormState();
}

class _ReportFormState extends State<ReportForm> {
  late Event _selected = widget.event;

  /// The chosen event, with its page from Core once loaded.
  Event get _event => AppStore.of(context).eventById(_selected.id) ?? _selected;
  late ReportCategory? _category = widget.initialCategory;
  ReportPhoto? _photo;
  bool _sending = false;
  String? _error;
  VenuePlace? _place;
  WaitTime? _waitTime;
  CrowdLevel? _crowdLevel;
  final _description = TextEditingController();

  /// Away from the venue, only lost items can be reported.
  bool get _near => AppStore.of(context).isNearVenue(_event);

  /// An event from Core without queue points has no queue to report.
  List<ReportCategory> get _categories => !_near
      ? const [ReportCategory.lostAndFound]
      : [
          for (final category in ReportCategory.values)
            if (category != ReportCategory.queue || _places.isNotEmpty)
              category,
        ];

  List<VenuePlace> get _places =>
      _event.places.isEmpty && !AppStore.of(context).sendsToCore(_event)
      ? _fallbackPlaces
      : _event.places;

  /// The category chosen, while it can still be reported.
  ReportCategory? get _chosen =>
      !_near ? ReportCategory.lostAndFound : _category;

  bool get _isValid => switch (_chosen) {
    null => false,
    ReportCategory.queue => _place != null && _waitTime != null,
    ReportCategory.crowd => _crowdLevel != null,
    ReportCategory.lostAndFound => _description.text.trim().isNotEmpty,
    _ => true,
  };

  @override
  void dispose() {
    _description.dispose();
    super.dispose();
  }

  Future<void> _send() async {
    final category = _chosen!;
    if (_description.text.trim().length > 500) {
      setState(() => _error = 'A descrição tem mais de 500 caracteres.');
      return;
    }
    setState(() {
      _sending = true;
      _error = null;
    });
    try {
      final report = await AppStore.read(context).sendReport(
        event: _event,
        category: category,
        place: category == ReportCategory.queue ? _place : null,
        waitTime: category == ReportCategory.queue ? _waitTime : null,
        crowdLevel: category == ReportCategory.crowd ? _crowdLevel : null,
        description: _description.text,
        photo: _photo,
      );
      if (mounted) widget.onSent(report);
    } on ReportsException catch (e) {
      if (mounted) setState(() => _error = _refusal(e.code));
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  /// Core's refusal, worded for the participant.
  static String _refusal(String code) => switch (code) {
    'RATE_LIMITED' => 'Já enviaste muitos reportes. Tenta mais tarde.',
    'NOT_AT_VENUE' =>
      'Não estás perto do recinto. Daqui só podes reportar perdidos e '
          'achados.',
    'LOCATION_REQUIRED' =>
      'Não conseguimos obter a tua localização. Ativa-a e tenta de novo.',
    'NOT_CONNECTED' => 'Já não estás ligado a este evento.',
    'EVENT_CLOSED' => 'Este evento já não aceita reportes.',
    'QUEUE_POINT_UNKNOWN' => 'Essa fila já não existe. Escolhe outra.',
    'IMAGE_TOO_LARGE' => 'A foto tem mais de 5 MB. Escolhe outra.',
    'IMAGE_TYPE_NOT_ACCEPTED' ||
    'IMAGE_INVALID' => 'Usa uma foto JPEG, PNG ou WebP.',
    'NETWORK' => 'Sem ligação. Tenta de novo.',
    _ => 'Não foi possível enviar o reporte. Tenta de novo.',
  };

  Future<void> _choosePhoto() async {
    final source = await showAppBottomSheet<PhotoSource>(
      context: context,
      builder: (context) => AppListGroup(
        children: [
          AppListTile(
            icon: Icons.photo_camera_outlined,
            title: 'Tirar foto',
            showChevron: false,
            onTap: () => Navigator.pop(context, PhotoSource.camera),
          ),
          AppListTile(
            icon: Icons.photo_library_outlined,
            title: 'Escolher da galeria',
            showChevron: false,
            onTap: () => Navigator.pop(context, PhotoSource.gallery),
          ),
        ],
      ),
    );
    if (source == null || !mounted) return;
    ReportPhoto? photo;
    try {
      photo = await AppStore.read(context).photoPicker.pick(source);
    } on Exception {
      if (mounted) {
        setState(
          () => _error = 'Não foi possível abrir a câmara ou a galeria.',
        );
      }
      return;
    }
    if (photo == null || !mounted) return;
    final refusal = photo.refusal;
    setState(() {
      _error = refusal;
      if (refusal == null) _photo = photo;
    });
  }

  Future<void> _chooseEvent(List<Event> events) async {
    final now = AppStore.read(context).now;
    final chosen = await showAppBottomSheet<Event>(
      context: context,
      builder: (context) => Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        spacing: AppSpacing.md,
        children: [
          Text('Eventos de hoje', style: AppTextStyles.sheetTitle),
          AppListGroup(
            children: [
              for (final event in events)
                AppListTile(
                  leading: EventThumbnail(
                    gradient: event.art.gradient,
                    size: 36,
                    radius: 8,
                  ),
                  title: event.name,
                  subtitle: _whenLabel(event, now),
                  trailing: event.id == _event.id
                      ? const Icon(Icons.check, color: AppColors.primary)
                      : null,
                  showChevron: false,
                  onTap: () => Navigator.pop(context, event),
                ),
            ],
          ),
        ],
      ),
    );
    if (chosen == null || chosen.id == _event.id || !mounted) return;
    setState(() {
      _selected = chosen;
      _place = null;
    });
    unawaited(AppStore.read(context).refreshEvent(chosen.id));
  }

  /// "A decorrer · Parque da Cidade" or "Hoje às 22:00 · Jardim do Palácio".
  static String _whenLabel(Event event, DateTime now) {
    final started = !event.start.isAfter(now);
    final when = started ? 'A decorrer' : 'Hoje às ${formatTime(event.start)}';
    return '$when · ${event.venue}';
  }

  @override
  Widget build(BuildContext context) {
    final desktop = widget.desktop;
    final store = AppStore.of(context);
    final today = store.eventsToday;
    final canChoose = today.length > 1;
    final category = _chosen;
    final tag = _near
        ? AppTag(
            label: desktop ? 'Estás no recinto' : 'No recinto',
            tone: AppTagTone.success,
            icon: Icons.check,
          )
        : AppTag(
            label: store.locationUnknown(_event)
                ? 'Sem localização'
                : 'Longe do recinto',
            icon: Icons.location_off_outlined,
          );
    final header = Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      spacing: AppSpacing.xs,
      children: [
        const AppFieldLabel('Evento'),
        Semantics(
          button: canChoose,
          label: canChoose ? 'Escolher outro evento de hoje' : null,
          child: InkWell(
            onTap: canChoose ? () => _chooseEvent(today) : null,
            borderRadius: const BorderRadius.all(AppRadii.field),
            child: EventContextRow(
              event: _event,
              subtitle: '${_event.venue} · agora',
              background: desktop ? AppColors.background : AppColors.surface,
              trailing: canChoose
                  ? Row(
                      mainAxisSize: MainAxisSize.min,
                      spacing: AppSpacing.xs,
                      children: [
                        tag,
                        const Icon(
                          Icons.expand_more,
                          color: AppColors.inkSecondary,
                        ),
                      ],
                    )
                  : tag,
            ),
          ),
        ),
      ],
    );
    final question = Text(
      'O que se passa?',
      style: desktop ? AppTextStyles.bodyLarge : AppTextStyles.headline,
    );
    final sendButton = AppButton(
      label: _sending ? 'A enviar…' : 'Enviar reporte',
      icon: Icons.send_outlined,
      expand: !desktop,
      onPressed: _isValid && !_sending ? _send : null,
    );
    final error = switch (_error) {
      final message? => Semantics(
        liveRegion: true,
        child: Text(
          message,
          style: AppTextStyles.bodySecondary.copyWith(color: AppColors.danger),
        ),
      ),
      null => null,
    };

    if (desktop) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        spacing: 18,
        children: [
          header,
          question,
          _categoryRow(),
          if (category != null)
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              spacing: AppSpacing.xl,
              children: [
                if (_detailFields().isNotEmpty)
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      spacing: AppSpacing.lg,
                      children: _detailFields(),
                    ),
                  ),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    spacing: AppSpacing.lg,
                    children: [_descriptionField(), _photoField()],
                  ),
                ),
              ],
            ),
          ?error,
          Row(
            mainAxisAlignment: MainAxisAlignment.end,
            spacing: AppSpacing.md,
            children: [
              AppButton.secondary(
                label: 'Cancelar',
                expand: false,
                onPressed: widget.onCancel,
              ),
              sendButton,
            ],
          ),
        ],
      );
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      spacing: AppSpacing.lg,
      children: [
        header,
        question,
        _categoryGrid(),
        if (category != null)
          AppPanel(
            title: '${category.label} · detalhes',
            padding: const EdgeInsets.symmetric(
              horizontal: AppSpacing.xl,
              vertical: AppSpacing.lg,
            ),
            children: [..._detailFields(), _descriptionField(), _photoField()],
          ),
        ?error,
        sendButton,
      ],
    );
  }

  Widget _tile(ReportCategory category) => AppCategoryTile(
    icon: category.icon,
    label: category.label,
    selected: _chosen == category,
    onTap: () => setState(() => _category = category),
  );

  /// Two columns; tiles in a row share the height of the taller one.
  Widget _categoryGrid() => Column(
    spacing: 10,
    children: [
      for (var i = 0; i < _categories.length; i += 2)
        IntrinsicHeight(
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            spacing: 10,
            children: [
              Expanded(child: _tile(_categories[i])),
              Expanded(
                child: i + 1 < _categories.length
                    ? _tile(_categories[i + 1])
                    : const SizedBox.shrink(),
              ),
            ],
          ),
        ),
    ],
  );

  Widget _categoryRow() => IntrinsicHeight(
    child: Row(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      spacing: 10,
      children: [
        for (final category in _categories) Expanded(child: _tile(category)),
        // Keeps a single tile at the width of five.
        for (var i = _categories.length; i < 5; i++) const Spacer(),
      ],
    ),
  );

  /// The fields only some categories have.
  List<Widget> _detailFields() => [
    if (_chosen == ReportCategory.queue) _placeField(),
    ?_detailField(),
  ];

  Widget _photoField() {
    final photo = _photo;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      spacing: AppSpacing.xs,
      children: [
        const AppFieldLabel('Foto (opcional · até 5 MB)'),
        if (photo == null)
          AppButton.secondary(
            label: 'Tirar foto ou escolher da galeria',
            icon: Icons.image_outlined,
            onPressed: _sending ? null : _choosePhoto,
          )
        else ...[
          ClipRRect(
            borderRadius: const BorderRadius.all(AppRadii.field),
            child: Image.memory(
              photo.bytes,
              height: 160,
              fit: BoxFit.cover,
              semanticLabel: 'Foto escolhida para o reporte',
              errorBuilder: (context, error, stack) =>
                  const SizedBox(height: 160),
            ),
          ),
          AppButton.link(
            label: 'Remover foto',
            onPressed: _sending ? null : () => setState(() => _photo = null),
          ),
        ],
      ],
    );
  }

  Widget _placeField() => AppSelectField<VenuePlace>(
    label: 'Onde?',
    value: _place,
    options: [
      for (final place in _places)
        AppSelectOption(value: place, label: place.name),
    ],
    onChanged: (place) => setState(() => _place = place),
  );

  Widget? _detailField() {
    final Widget control;
    final String label;
    switch (_chosen) {
      case ReportCategory.queue:
        label = 'Tempo de espera';
        control = AppSegmentedControl<WaitTime>(
          selected: _waitTime,
          onChanged: (v) => setState(() => _waitTime = v),
          segments: [
            for (final wait in WaitTime.values)
              AppSegment(value: wait, label: wait.label),
          ],
        );
      case ReportCategory.crowd:
        label = 'Quanta gente?';
        control = AppSegmentedControl<CrowdLevel>(
          selected: _crowdLevel,
          onChanged: (v) => setState(() => _crowdLevel = v),
          segments: [
            for (final level in CrowdLevel.values)
              AppSegment(value: level, label: level.label),
          ],
        );
      default:
        return null;
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      spacing: AppSpacing.xs,
      children: [AppFieldLabel(label), control],
    );
  }

  Widget _descriptionField() {
    final lost = _chosen == ReportCategory.lostAndFound;
    return AppTextField.multiline(
      label: lost ? 'O que perdeste?' : 'Descrição',
      optional: !lost,
      minLines: 2,
      controller: _description,
      hint: lost ? 'Ex.: carteira preta perto do bar' : 'O que estás a ver?',
      onChanged: (_) => setState(() {}),
    );
  }
}
