import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:go_router/go_router.dart';

import '../../data/app_store.dart';
import '../../data/events_api.dart';
import '../../data/models.dart';
import '../../ui/ui.dart';
import '../../utils/pt_format.dart';
import '../event/event_loading.dart';
import '../shared/event_context_row.dart';
import '../shared/shell.dart';
import '../shared/ticket_card.dart';

/// P17 · Pedidos da organização: confirmations, multiple choice questions
/// and ideas the organization asks the event's participants for. Each
/// participant sees only their own answer.
class RequestsScreen extends StatefulWidget {
  const RequestsScreen({super.key, required this.eventId});

  final String eventId;

  @override
  State<RequestsScreen> createState() => _RequestsScreenState();
}

class _RequestsScreenState extends State<RequestsScreen>
    with RefreshesEvent<RequestsScreen> {
  @override
  String eventIdOf(RequestsScreen widget) => widget.eventId;

  /// Sends the answer; true once it is saved.
  Future<bool> _answer(Survey survey, String answer) async {
    final store = AppStore.read(context);
    try {
      await store.answerSurvey(survey, answer);
      if (mounted) {
        showMessage(
          context,
          survey.type == SurveyType.idea
              ? 'Ideia partilhada. Obrigado!'
              : 'Resposta enviada. Obrigado!',
        );
      }
      return true;
    } on EventsException catch (e) {
      if (mounted) showMessage(context, _answerError(e.code));
      return false;
    }
  }

  @override
  Widget build(BuildContext context) {
    final store = AppStore.of(context);
    final eventId = widget.eventId;
    final event = store.eventById(eventId);
    if (event == null) {
      return AppPage(
        title: 'Pedidos',
        children: [missingEventState(context, store, eventId)],
      );
    }
    final now = store.now;
    final surveys = store.surveysFor(eventId);
    final count = surveys.length;
    final urgent = surveys
        .where((s) => s.urgent && s.open && s.myAnswer == null)
        .length;
    final cards = [
      for (final survey in surveys)
        _SurveyCard(
          key: ValueKey(survey.id),
          survey: survey,
          source: event.organizer,
          now: now,
          onAnswer: (answer) => _answer(survey, answer),
        ),
    ];
    final empty = count == 0
        ? const AppEmptyState(
            icon: Icons.chat_bubble_outline,
            message: 'Sem pedidos da organização',
          )
        : null;

    if (isDesktopLayout(context)) {
      final ticket = store.ticketFor(eventId);
      return Scaffold(
        appBar: const CrowdedWebHeader(currentIndex: Sections.wallet),
        body: ListView(
          padding: const EdgeInsets.symmetric(vertical: 40),
          children: [
            Center(
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 1200),
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 40),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    spacing: AppSpacing.xxl,
                    children: [
                      AppBreadcrumbs(
                        items: [
                          AppBreadcrumb(
                            'Os meus eventos',
                            onTap: () => context.go('/events'),
                          ),
                          AppBreadcrumb(
                            event.name,
                            onTap: () => context.go('/event/${event.id}'),
                          ),
                          const AppBreadcrumb('Pedidos da organização'),
                        ],
                      ),
                      Row(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        spacing: 24,
                        children: [
                          SizedBox(
                            width: 380,
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.stretch,
                              spacing: AppSpacing.lg,
                              children: [
                                if (ticket != null)
                                  TicketCard(ticket: ticket, now: now),
                                AppPanel(
                                  title: 'Pedidos da organização',
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: AppSpacing.xl,
                                    vertical: AppSpacing.lg,
                                  ),
                                  spacing: AppSpacing.sm,
                                  children: [
                                    Text(
                                      'Confirmações, sondagens e ideias que '
                                      'a organização te pede.',
                                      style: AppTextStyles.footnote.copyWith(
                                        height: 1.4,
                                      ),
                                    ),
                                  ],
                                ),
                              ],
                            ),
                          ),
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.stretch,
                              spacing: AppSpacing.lg,
                              children: [
                                Text(
                                  'Pedidos ($count)',
                                  style: AppTextStyles.title.copyWith(
                                    fontSize: 20,
                                    fontWeight: FontWeight.w600,
                                  ),
                                ),
                                ?empty,
                                ...cards,
                              ],
                            ),
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ],
        ),
      );
    }

    return AppPage(
      title: 'Pedidos',
      showReportButton: true,
      children: [
        EventContextRow(
          event: event,
          subtitle: [
            count == 1
                ? '1 pedido da organização'
                : '$count pedidos da '
                      'organização',
            if (urgent > 0) urgent == 1 ? '1 urgente' : '$urgent urgentes',
          ].join(' · '),
        ),
        ?empty,
        ...cards,
      ],
    );
  }
}

/// Header line of a request card: tags on the left, time on the right.
class _CardHeader extends StatelessWidget {
  const _CardHeader({required this.tags, required this.when});

  final List<Widget> tags;
  final String when;

  @override
  Widget build(BuildContext context) {
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      spacing: AppSpacing.sm,
      children: [
        Expanded(
          child: Wrap(
            spacing: AppSpacing.xs,
            runSpacing: AppSpacing.xs,
            children: tags,
          ),
        ),
        Text(when, style: AppTextStyles.caption),
      ],
    );
  }
}

const _cardPadding = EdgeInsets.all(AppSpacing.xl);

/// The participant's message when Core refuses an answer.
String _answerError(String code) => switch (code) {
  'SURVEY_CLOSED' => 'Este pedido já terminou.',
  'SURVEY_NOT_FOUND' => 'Este pedido já não existe.',
  'SURVEY_ANSWER_INVALID' =>
    'Esta resposta já não está disponível. Abre os pedidos de novo.',
  'SURVEY_ANSWER_TOO_LONG' =>
    'Escreve a tua ideia em 500 caracteres, no máximo.',
  'NOT_CONNECTED' => 'Já não estás ligado a este evento.',
  'NETWORK' => 'Sem ligação. Tenta novamente.',
  _ => 'Não foi possível enviar a resposta. Tenta novamente.',
};

/// A request with what the participant can do: answer it while it is open,
/// see their answer once given, or see that it ended.
class _SurveyCard extends StatefulWidget {
  const _SurveyCard({
    super.key,
    required this.survey,
    required this.source,
    required this.now,
    required this.onAnswer,
  });

  final Survey survey;

  /// The organization that asks.
  final String source;
  final DateTime now;

  /// Sends the answer; true once it is saved.
  final Future<bool> Function(String answer) onAnswer;

  @override
  State<_SurveyCard> createState() => _SurveyCardState();
}

class _SurveyCardState extends State<_SurveyCard> {
  final _idea = TextEditingController();
  String? _choice;
  bool _sending = false;

  @override
  void dispose() {
    _idea.dispose();
    super.dispose();
  }

  Future<void> _send(String answer) async {
    setState(() => _sending = true);
    final saved = await widget.onAnswer(answer);
    if (!mounted) return;
    setState(() => _sending = false);
    if (saved) _idea.clear();
  }

  @override
  Widget build(BuildContext context) {
    final survey = widget.survey;
    final answer = survey.myAnswer;
    final waiting = survey.open && answer == null;
    final closesAt = survey.closesAt;
    final done = AppTextStyles.caption.copyWith(
      color: AppColors.success,
      fontWeight: FontWeight.w600,
    );
    return AppPanel(
      padding: _cardPadding,
      spacing: 10,
      borderColor: survey.urgent && waiting ? AppColors.dangerBorder : null,
      children: [
        _CardHeader(
          tags: [
            if (survey.urgent)
              const AppTag(
                label: 'URGENTE',
                tone: AppTagTone.danger,
                icon: Icons.warning_amber_rounded,
              ),
            if (survey.type == SurveyType.idea)
              const AppTag(
                label: 'Ideia',
                tone: AppTagTone.warning,
                icon: Icons.lightbulb_outline,
              )
            else
              AppTag(label: survey.type.label, tone: AppTagTone.info),
          ],
          when: formatSentAgo(survey.publishedAt, now: widget.now),
        ),
        Text(survey.text, style: AppTextStyles.headline),
        if (waiting && closesAt != null)
          Text(
            'Responde até às ${formatTime(closesAt)}.',
            style: AppTextStyles.body.copyWith(fontSize: 14, height: 1.4),
          ),
        if (answer != null)
          Text(
            survey.type == SurveyType.idea
                ? 'Partilhaste a tua ideia. Obrigado!'
                : 'Respondeste: $answer',
            style: done,
          )
        else if (!survey.open)
          Text('Pedido terminado', style: AppTextStyles.caption)
        else
          ..._answering(survey),
        Text(widget.source, style: AppTextStyles.source),
      ],
    );
  }

  List<Widget> _answering(Survey survey) {
    final enabled = !_sending;
    switch (survey.type) {
      case SurveyType.confirmation:
        // The first option ("Sim") is the main button, on the right.
        final options = survey.options.reversed.toList();
        return [
          Row(
            spacing: 10,
            children: [
              for (final (n, option) in options.indexed)
                Expanded(
                  child: n == options.length - 1
                      ? AppButton(
                          label: option,
                          onPressed: enabled ? () => _send(option) : null,
                        )
                      : AppButton.secondary(
                          label: option,
                          onPressed: enabled ? () => _send(option) : null,
                        ),
                ),
            ],
          ),
        ];
      case SurveyType.choice:
        final choice = _choice;
        return [
          for (final option in survey.options)
            AppOptionTile(
              label: option,
              selected: choice == option,
              onTap: enabled ? () => setState(() => _choice = option) : null,
            ),
          AppButton(
            label: 'Responder',
            onPressed: enabled && choice != null ? () => _send(choice) : null,
          ),
        ];
      case SurveyType.idea:
        return [
          Semantics(
            label: survey.text,
            child: TextField(
              controller: _idea,
              minLines: 2,
              maxLines: 5,
              inputFormatters: [LengthLimitingTextInputFormatter(500)],
              onChanged: (_) => setState(() {}),
              style: AppTextStyles.body.copyWith(height: 1.4),
              decoration: appInputDecoration(hint: 'Escreve a tua ideia…'),
            ),
          ),
          Align(
            alignment: Alignment.centerRight,
            child: AppButton(
              label: 'Partilhar ideia',
              size: AppButtonSize.small,
              expand: false,
              onPressed: enabled && _idea.text.trim().isNotEmpty
                  ? () => _send(_idea.text)
                  : null,
            ),
          ),
        ];
    }
  }
}
