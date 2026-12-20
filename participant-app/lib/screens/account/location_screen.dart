import 'package:flutter/material.dart';

import '../../data/app_store.dart';
import '../../data/reports_api.dart';
import '../shared/shell.dart';
import 'account_layout.dart';

/// Conta · Localização: gives or withdraws the consent asked in P10, as
/// easily as it was given.
class LocationScreen extends StatelessWidget {
  const LocationScreen({super.key});

  Future<void> _change(BuildContext context, bool allowed) async {
    final store = AppStore.read(context);
    try {
      await store.changeLocationConsent(allowed);
    } on ReportsException {
      if (context.mounted) {
        showMessage(context, 'Não foi possível guardar. Tenta de novo.');
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final store = AppStore.of(context);
    final children = <Widget>[
      PreferencePanel(
        children: [
          PreferenceSwitchTile(
            icon: Icons.my_location,
            title: 'Usar a minha localização',
            subtitle: store.locationAllowed
                ? 'Para reportar e responder a pedidos de confirmação no '
                      'recinto.'
                : 'Sem ela, não podes reportar no recinto nem recebes '
                      'pedidos de confirmação.',
            value: store.locationAllowed,
            onChanged: (allowed) => _change(context, allowed),
          ),
        ],
      ),
    ];

    return AppPage(
      title: 'Localização',
      leadingLabel: 'Conta',
      section: Sections.account,
      desktopBody: AccountDesktopFrame(
        section: AccountSection.location,
        title: 'Localização',
        children: children,
      ),
      children: children,
    );
  }
}
