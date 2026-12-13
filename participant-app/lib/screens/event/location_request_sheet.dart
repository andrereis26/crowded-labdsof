import 'package:flutter/material.dart';

import '../../ui/ui.dart';

/// What the location is asked for.
enum LocationPurpose { presence, directions }

/// P10 · Pedido de localização: asked once, when the participant reports or
/// confirms something at the venue, or asks for the way there. Returns true
/// when allowed.
Future<bool> showLocationRequest(
  BuildContext context,
  String eventName, {
  LocationPurpose purpose = LocationPurpose.presence,
}) async {
  final allowed = await showAppBottomSheet<bool>(
    context: context,
    builder: (context) => Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      spacing: AppSpacing.lg,
      children: [
        Center(
          child: Container(
            padding: const EdgeInsets.all(AppSpacing.xl),
            decoration: const BoxDecoration(
              color: AppColors.primarySoft,
              shape: BoxShape.circle,
            ),
            child: const Icon(
              Icons.my_location,
              size: 32,
              color: AppColors.primary,
            ),
          ),
        ),
        Text(
          purpose == LocationPurpose.presence
              ? 'Confirmar que estás no recinto'
              : 'Ver o caminho até ao recinto',
          textAlign: TextAlign.center,
          style: AppTextStyles.title,
        ),
        Text(
          purpose == LocationPurpose.presence
              ? 'Pedimos a tua localização só para confirmar que estás no '
                    '$eventName. Assim, os reportes são mais fiáveis.'
              : 'Usamos a tua localização aproximada só para mostrar o '
                    'caminho até ao $eventName. Não a guardamos.',
          textAlign: TextAlign.center,
          style: AppTextStyles.bodySecondary.copyWith(fontSize: 15),
        ),
        AppButton(
          label: 'Permitir localização',
          onPressed: () => Navigator.of(context).pop(true),
        ),
        AppButton.link(
          label: 'Agora não',
          onPressed: () => Navigator.of(context).pop(false),
        ),
      ],
    ),
  );
  return allowed ?? false;
}
