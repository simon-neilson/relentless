import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_providers.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import 'day_data.dart';
import 'log_date.dart';

/// Recent days with nothing logged, newest first (`GET /days/gaps`,
/// FR-BACK-07). Empty if they can't be loaded: the prompt is a nicety.
final gapsProvider = FutureProvider<List<DateTime>>((ref) async {
  ref.watch(entriesChangedProvider);
  try {
    final response = await ref.watch(apiProvider).entries.getDaysGaps();
    return [
      for (final day in response.days ?? const <String>[]) parseIsoDate(day),
    ];
  } on Object {
    return const [];
  }
});

/// The gap the card offers: the newest unlogged day, and the run of
/// unlogged days before it, oldest first.
List<DateTime> newestGap(List<DateTime> newestFirst) {
  if (newestFirst.isEmpty) return const [];
  final run = [newestFirst.first];
  for (final day in newestFirst.skip(1)) {
    if (calendarDaysBetween(day, run.last) != 1) break;
    run.add(day);
  }
  return run.reversed.toList();
}

/// A gentle card for an unlogged day or run of days (FR-BACK-07): "Nothing
/// logged on Tue 24 Nov: tell me roughly what happened?" Tapping it starts
/// on that day, or on filling in the run; the cross puts it away.
class GapsCard extends ConsumerWidget {
  const GapsCard({
    super.key,
    required this.dismissed,
    required this.onDay,
    required this.onRun,
    required this.onDismiss,
  });

  /// The gap the person put away.
  final DateTime? dismissed;

  final ValueChanged<DateTime> onDay;
  final ValueChanged<List<DateTime>> onRun;
  final ValueChanged<DateTime> onDismiss;

  static final _day = DateFormat('EEE d MMM');

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final gap = newestGap(ref.watch(gapsProvider).value ?? const []);
    if (gap.isEmpty || gap.last == dismissed) return const SizedBox.shrink();
    final single = gap.length == 1;
    final text = single
        ? l10n.gapsOneDay(_day.format(gap.single))
        : l10n.gapsDays(_day.format(gap.first), _day.format(gap.last));
    return Padding(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s8,
        TokenLayout.screenPaddingX,
        0,
      ),
      child: GlassCard(
        padding: EdgeInsets.zero,
        child: InkWell(
          borderRadius: BorderRadius.circular(TokenRadius.card),
          onTap: () => single ? onDay(gap.single) : onRun(gap),
          child: Padding(
            padding: const EdgeInsets.fromLTRB(
              TokenSpace.s16,
              TokenSpace.s4,
              TokenSpace.s4,
              TokenSpace.s4,
            ),
            child: Row(
              children: [
                const Icon(
                  LucideIcons.calendarDays,
                  size: 20,
                  color: TokenColors.accentLight,
                ),
                const SizedBox(width: TokenSpace.s12),
                Expanded(child: Text(text, style: TokenText.bodyS)),
                IconButton(
                  tooltip: l10n.gapsDismiss,
                  icon: const Icon(LucideIcons.x, size: 18),
                  onPressed: () => onDismiss(gap.last),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
