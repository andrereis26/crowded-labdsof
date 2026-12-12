import 'dart:async';

import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:qr_flutter/qr_flutter.dart';

import '../../data/app_store.dart';
import '../../data/models.dart';
import '../../ui/ui.dart';
import '../../utils/pt_format.dart';
import '../shared/shell.dart';

/// On the web the code shows for two minutes after the password (P19).
const _webRevealSeconds = 120;

/// P19 · Código de entrada. The app shows it straight away, also
/// offline; the website asks for the password first and hides it again
/// after two minutes.
class EntryCodeScreen extends StatefulWidget {
  const EntryCodeScreen({super.key, required this.eventId});

  final String eventId;

  @override
  State<EntryCodeScreen> createState() => _EntryCodeScreenState();
}

class _EntryCodeScreenState extends State<EntryCodeScreen> {
  final _password = TextEditingController();
  Timer? _timer;
  int _secondsLeft = 0;
  String? _passwordError;

  /// The code to draw: the one the device kept, then Core's.
  String? _code;
  EntryCodeProblem? _problem;
  bool _loading = false;
  bool _asked = false;

  /// Asks Core for the code, once the screen may show it. The device's copy
  /// is drawn meanwhile, so the code appears without waiting for the network.
  void _load(AppStore store) {
    _asked = true;
    _code ??= store.savedEntryCode(widget.eventId);
    setState(() {
      _loading = _code == null;
      _problem = null;
    });
    store.loadEntryCode(widget.eventId).then((result) {
      if (!mounted) return;
      setState(() {
        _loading = false;
        _code = result.value;
        _problem = result.problem;
      });
    });
  }

  void _loadSoon(AppStore store) {
    if (_asked) return;
    _asked = true;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) _load(store);
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    _password.dispose();
    super.dispose();
  }

  void _reveal() {
    if (_password.text.isEmpty) {
      setState(() => _passwordError = 'Introduz a tua palavra-passe.');
      return;
    }
    _password.clear();
    _timer?.cancel();
    _load(AppStore.of(context));
    setState(() {
      _passwordError = null;
      _secondsLeft = _webRevealSeconds;
    });
    _timer = Timer.periodic(const Duration(seconds: 1), (timer) {
      setState(() => _secondsLeft--);
      if (_secondsLeft <= 0) {
        timer.cancel();
        _asked = false;
        _code = null;
      }
    });
  }

  @override
  Widget build(BuildContext context) {
    final store = AppStore.of(context);
    final ticket = store.ticketFor(widget.eventId);
    if (ticket == null) {
      return AppPage(
        leadingLabel: 'Fechar',
        showBackChevron: false,
        children: [
          AppErrorState(
            message: 'Não tens bilhete para este evento',
            retryLabel: 'Voltar aos meus eventos',
            onRetry: () => context.go('/events'),
          ),
        ],
      );
    }

    if (!isDesktopLayout(context)) {
      if (ticket.hasEntryCode) _loadSoon(store);
      return AppPage(
        title: 'Código de entrada',
        leadingLabel: 'Fechar',
        showBackChevron: false,
        background: AppColors.surface,
        maxWidth: 420,
        children: [
          _EntryCodeContent(
            ticket: ticket,
            holder: store.userName,
            now: store.now,
            code: _code,
            problem: _problem,
            loading: _loading,
            onRetry: () => _load(store),
          ),
        ],
      );
    }

    final revealed = _secondsLeft > 0 || !ticket.hasEntryCode;
    final minutes = _secondsLeft ~/ 60;
    final seconds = (_secondsLeft % 60).toString().padLeft(2, '0');
    return Scaffold(
      appBar: const CrowdedWebHeader(currentIndex: Sections.wallet),
      body: ListView(
        padding: const EdgeInsets.symmetric(
          horizontal: AppSpacing.screen,
          vertical: 40,
        ),
        children: [
          Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 560),
              child: AppFloatingCard(
                padding: const EdgeInsets.all(36),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  spacing: AppSpacing.xl,
                  children: [
                    Row(
                      spacing: AppSpacing.sm,
                      children: [
                        Expanded(
                          child: Wrap(
                            spacing: AppSpacing.sm,
                            runSpacing: AppSpacing.xs,
                            crossAxisAlignment: WrapCrossAlignment.center,
                            children: [
                              Text(
                                'Código de entrada',
                                style: AppTextStyles.bodyStrong.copyWith(
                                  color: AppColors.inkSecondary,
                                ),
                              ),
                              if (_secondsLeft > 0)
                                AppTag(
                                  label:
                                      'Confirmado · esconde-se em '
                                      '$minutes:$seconds',
                                  tone: AppTagTone.success,
                                  icon: Icons.lock_outline,
                                ),
                            ],
                          ),
                        ),
                        AppCircleButton(
                          icon: Icons.close,
                          semanticLabel: 'Fechar',
                          size: 32,
                          onPressed: () => AppPage.goBack(context),
                        ),
                      ],
                    ),
                    if (revealed)
                      _EntryCodeContent(
                        ticket: ticket,
                        holder: store.userName,
                        now: store.now,
                        desktop: true,
                        code: _code,
                        problem: _problem,
                        loading: _loading,
                        onRetry: () => _load(store),
                      )
                    else
                      _PasswordStep(
                        controller: _password,
                        errorText: _passwordError,
                        onSubmit: _reveal,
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
}

/// Asks for the password before showing the code on the website.
class _PasswordStep extends StatelessWidget {
  const _PasswordStep({
    required this.controller,
    required this.errorText,
    required this.onSubmit,
  });

  final TextEditingController controller;
  final String? errorText;
  final VoidCallback onSubmit;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      spacing: AppSpacing.xl,
      children: [
        const AppResultHeader(
          icon: Icons.lock_outline,
          tone: AppTagTone.info,
          title: 'Confirma que és tu',
          message:
              'No site, o código só aparece depois da palavra-passe e '
              'durante 2 minutos. Na app aparece sempre, mesmo sem rede.',
        ),
        AppTextField(
          label: 'Palavra-passe',
          controller: controller,
          obscureText: true,
          autofillHints: const [AutofillHints.password],
          textInputAction: TextInputAction.done,
          errorText: errorText,
          onSubmitted: (_) => onSubmit(),
        ),
        AppButton(
          label: 'Mostrar código',
          icon: Icons.qr_code_2,
          onPressed: onSubmit,
        ),
      ],
    );
  }
}

class _EntryCodeContent extends StatelessWidget {
  const _EntryCodeContent({
    required this.ticket,
    required this.holder,
    required this.now,
    required this.code,
    required this.problem,
    required this.loading,
    required this.onRetry,
    this.desktop = false,
  });

  final Ticket ticket;
  final String holder;
  final DateTime now;
  final bool desktop;

  /// The text of the QR code, null while it loads or when it cannot be shown.
  final String? code;
  final EntryCodeProblem? problem;
  final bool loading;
  final VoidCallback onRetry;

  /// How and when the ticket was imported ("importado de PDF em 12 nov"), or
  /// null when Core's list does not say.
  String? get _imported {
    final origin = ticket.origin;
    final at = ticket.importedAt;
    if (origin == null || at == null) return null;
    final label = origin.label;
    return '${label[0].toLowerCase()}${label.substring(1)} em '
        '${formatDayMonth(at)}';
  }

  /// The last digits of the code, which tell two tickets apart without showing
  /// it.
  String? get _reference {
    final value = code;
    if (value == null) return null;
    return ticket.codeReference ??
        (value.length < 4 ? null : value.substring(value.length - 4));
  }

  @override
  Widget build(BuildContext context) {
    final event = ticket.event;
    final imported = _imported;
    final fields = [
      if (ticket.gate != null) ('PORTA', ticket.gate!),
      if (ticket.seat != null) ('LUGAR', ticket.seat!),
      ('TITULAR', holder),
    ];

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      spacing: AppSpacing.xl,
      children: [
        Column(
          spacing: 4,
          children: [
            Text(
              event.name,
              textAlign: TextAlign.center,
              style: AppTextStyles.title.copyWith(fontSize: desktop ? 26 : 24),
            ),
            Text(
              '${formatRelativeDaySentence(event.start, now)} · '
              '${formatTime(event.start)} · ${event.place}',
              textAlign: TextAlign.center,
              style: AppTextStyles.bodySecondary.copyWith(height: 1.2),
            ),
          ],
        ),
        if (ticket.hasEntryCode && code == null)
          if (problem == null)
            const AppLoadingState(message: 'A carregar o código de entrada')
          else
            AppErrorState(
              message: switch (problem!) {
                EntryCodeProblem.offline =>
                  'Sem ligação. Liga-te à rede para ver o código de entrada.',
                EntryCodeProblem.gone =>
                  'Este bilhete já não está na tua conta.',
                EntryCodeProblem.sessionEnded =>
                  'A tua sessão terminou. Entra outra vez.',
                EntryCodeProblem.failed =>
                  'Não foi possível obter o código de entrada.',
              },
              onRetry: onRetry,
            )
        else if (ticket.hasEntryCode) ...[
          Center(
            child: Container(
              padding: const EdgeInsets.all(AppSpacing.xxl),
              decoration: BoxDecoration(
                color: AppColors.surface,
                borderRadius: const BorderRadius.all(Radius.circular(20)),
                border: Border.all(color: AppColors.border),
              ),
              child: EntryCodeImage(data: code!, size: desktop ? 240 : 250),
            ),
          ),
          if (_reference != null)
            Text(
              'Ref. •••• $_reference',
              textAlign: TextAlign.center,
              style: AppTextStyles.label.copyWith(
                color: AppColors.inkSecondary,
              ),
            ),
          Container(
            padding: const EdgeInsets.symmetric(vertical: AppSpacing.lg),
            decoration: const BoxDecoration(
              border: Border.symmetric(
                horizontal: BorderSide(color: AppColors.border),
              ),
            ),
            child: Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              spacing: AppSpacing.md,
              children: [
                for (final (label, value) in fields)
                  if (desktop)
                    Expanded(child: _Field(label, value, centered: true))
                  else
                    // The holder's email can be long: it shrinks, with "…".
                    Flexible(child: _Field(label, value)),
              ],
            ),
          ),
          if (desktop)
            Row(
              spacing: 10,
              children: [
                const Icon(
                  Icons.smartphone,
                  size: 18,
                  color: AppColors.inkSecondary,
                ),
                Expanded(
                  child: Text(
                    'Para entrar, mostra este código no telemóvel.',
                    style: AppTextStyles.footnote,
                  ),
                ),
              ],
            ),
          _OriginNote(
            imported == null ? 'QR do bilhete' : 'QR do bilhete · $imported',
            strong: true,
          ),
        ] else ...[
          Container(
            padding: const EdgeInsets.symmetric(
              horizontal: AppSpacing.xxl,
              vertical: 28,
            ),
            decoration: const BoxDecoration(
              color: AppColors.background,
              borderRadius: BorderRadius.all(Radius.circular(20)),
            ),
            child: Column(
              spacing: AppSpacing.md,
              children: [
                const Icon(
                  Icons.qr_code_2,
                  size: 48,
                  color: AppColors.inkSecondary,
                ),
                Text(
                  'Código de entrada não disponível',
                  textAlign: TextAlign.center,
                  style: AppTextStyles.buttonLarge,
                ),
                Text(
                  'Sem o código QR, o bilhete não pode ser usado à entrada. '
                  'Importa de novo o PDF original.',
                  textAlign: TextAlign.center,
                  style: AppTextStyles.bodySecondary.copyWith(height: 1.2),
                ),
              ],
            ),
          ),
          _OriginNote(
            imported == null
                ? 'Bilhete sem código'
                : 'Bilhete $imported · sem código',
          ),
        ],
      ],
    );
  }
}

class _Field extends StatelessWidget {
  const _Field(this.label, this.value, {this.centered = false});

  final String label;
  final String value;
  final bool centered;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: centered
          ? CrossAxisAlignment.center
          : CrossAxisAlignment.start,
      spacing: 2,
      children: [
        Text(
          label,
          style: AppTextStyles.tabLabel.copyWith(
            color: AppColors.inkSecondary,
            letterSpacing: 0.6,
          ),
        ),
        Text(
          value,
          style: AppTextStyles.bodyLarge,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
        ),
      ],
    );
  }
}

/// Grey note on where the code came from.
class _OriginNote extends StatelessWidget {
  const _OriginNote(this.text, {this.strong = false});

  final String text;
  final bool strong;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(
        horizontal: AppSpacing.lg,
        vertical: AppSpacing.md,
      ),
      decoration: const BoxDecoration(
        color: AppColors.background,
        borderRadius: BorderRadius.all(AppRadii.button),
      ),
      child: Text(
        text,
        style: strong
            ? AppTextStyles.caption.copyWith(
                color: AppColors.ink,
                fontWeight: FontWeight.w600,
                height: 1.2,
              )
            : AppTextStyles.caption.copyWith(height: 1.2),
      ),
    );
  }
}

/// The ticket's entry code drawn as a QR code, black on white so that a
/// scanner reads it.
class EntryCodeImage extends StatelessWidget {
  const EntryCodeImage({super.key, required this.data, this.size = 250});

  final String data;
  final double size;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: 'Código de entrada',
      image: true,
      // The QR code's own label would be read a second time.
      excludeSemantics: true,
      child: QrImageView(
        data: data,
        size: size,
        backgroundColor: AppColors.surface,
        errorCorrectionLevel: QrErrorCorrectLevel.M,
        gapless: false,
      ),
    );
  }
}
