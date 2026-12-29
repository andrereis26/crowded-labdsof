import 'dart:math';

import 'package:flutter/material.dart';

import '../../data/models.dart';
import '../../ui/ui.dart';
import '../shared/ticket_card.dart';

/// The events as overlapping cards, like the passes in an iPhone wallet: each
/// covered card keeps its name, date, venue, change and alerts in sight, and
/// the last one shows whole. A tapped card rises whole to the top of its
/// event's page ([ConnectionCard] is a [Hero]).
class WalletStack extends StatelessWidget {
  const WalletStack({
    super.key,
    required this.connections,
    required this.now,
    required this.onOpen,
  });

  final List<ConnectedEvent> connections;
  final DateTime now;
  final ValueChanged<Event> onOpen;

  /// What stays in sight of a covered card, at the normal text size.
  static const _peek = 72.0;
  static const _peekPerNote = 20.0;

  /// Whether the cards can overlap: there is more than one, and the text is
  /// not so enlarged that a covered card would hide part of it.
  static bool fits(BuildContext context, List<ConnectedEvent> connections) =>
      connections.length > 1 &&
      MediaQuery.textScalerOf(context).scale(1) <= 1.3;

  @override
  Widget build(BuildContext context) {
    final scale = max(1.0, MediaQuery.textScalerOf(context).scale(1));
    final cardHeight = WalletCard.height * scale;
    final tops = <double>[];
    var top = 0.0;
    for (final connection in connections) {
      tops.add(top);
      final notes = eventNotes(connection.event).length;
      top += scale * (_peek + _peekPerNote * notes);
    }

    return SizedBox(
      height: tops.last + cardHeight,
      child: Stack(
        clipBehavior: Clip.none,
        children: [
          for (final (i, connection) in connections.indexed)
            Positioned(
              top: tops[i],
              left: 0,
              right: 0,
              height: cardHeight,
              child: ConnectionCard(
                event: connection.event,
                ticket: connection.ticket,
                now: now,
                onTap: () => onOpen(connection.event),
              ),
            ),
        ],
      ),
    );
  }
}
