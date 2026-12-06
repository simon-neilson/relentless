import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../log/entry_class.dart';
import '../log/entry_view.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../../routing/app_routes.dart';
import '../stats/stats_format.dart';

/// The day's entries on Today: all-day ones grouped apart, then the rest in
/// time order (FR-TRD-18), with the day's history and undo.
class TodayTimeline extends StatelessWidget {
  const TodayTimeline({super.key, required this.entries, required this.date});

  final AsyncValue<DayView> entries;

  /// The day, as the API writes it.
  final String date;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final list = switch (entries) {
      AsyncData(:final value) => value.entries,
      _ => const <Entry>[],
    };
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(child: SectionLabel(l10n.timeline)),
              TextButton.icon(
                onPressed: () => context.push(AppRoutes.logDayHistory(date)),
                icon: const Icon(LucideIcons.history, size: 16),
                label: Text(l10n.historyAndUndo),
              ),
            ],
          ),
          if (entries is AsyncError)
            Text(
              l10n.timelineUnavailable,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            )
          else if (list.isEmpty)
            Text(
              l10n.timelineEmpty,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            )
          else ...[
            // All-day entries (a day's steps, a weigh-in with no time) in
            // their own group above the timed ones (FR-TRD-18).
            for (final (title, group) in [
              (
                l10n.timelineAllDay,
                [
                  for (final e in list)
                    if (e.time == null) e,
                ],
              ),
              (
                l10n.timelineByTime,
                [
                  for (final e in list)
                    if (e.time != null) e,
                ],
              ),
            ])
              if (group.isNotEmpty) ...[
                Padding(
                  padding: const EdgeInsets.only(top: TokenSpace.s8),
                  child: Semantics(
                    header: true,
                    child: Text(
                      title,
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                  ),
                ),
                for (final entry in group) _EntryRow(entry: entry),
              ],
          ],
        ],
      ),
    );
  }
}

class _EntryRow extends StatelessWidget {
  const _EntryRow({required this.entry});

  final Entry entry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final amount = switch (entry.kind) {
      EntryKind.food => '${StatsFormat.whole(entry.food?.kcal)} ${l10n.kcal}',
      // A session that burned nothing shows its steps or minutes (FR-TRN-41).
      EntryKind.activity => switch (burnShown(entry.activity)) {
        final kcal? => '−${StatsFormat.whole(kcal)} ${l10n.kcal}',
        null =>
          entry.activity?.steps != null
              ? '${StatsFormat.whole(entry.activity!.steps)} ${l10n.stepsUnit}'
              : entry.activity?.durationMin != null
              ? l10n.logMinutes(StatsFormat.whole(entry.activity!.durationMin))
              : '',
      },
      EntryKind.measurement =>
        '${StatsFormat.oneDp(entry.measurement?.value)} ${entry.measurement?.unit ?? ''}',
      _ => '',
    };
    final provenance = switch (entry.provenance) {
      EntryProvenance.estimated => l10n.provenanceEstimated,
      EntryProvenance.reconstructed => l10n.provenanceReconstructed,
      _ => null,
    };
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
      child: Row(
        children: [
          SizedBox(
            width: 48,
            child: Text(
              entry.time == null ? '' : entry.time!.substring(0, 5),
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ),
          EntryKindChip(entry: entry, size: 28),
          const SizedBox(width: TokenSpace.s10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(entry.description ?? '', style: TokenText.bodyS),
                if (provenance != null)
                  Padding(
                    padding: const EdgeInsets.only(top: 2),
                    child: Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 6,
                        vertical: 1,
                      ),
                      decoration: BoxDecoration(
                        borderRadius: BorderRadius.circular(TokenRadius.pill),
                        border: Border.all(color: TokenColors.borderGlass),
                      ),
                      child: Text(
                        provenance,
                        style: TokenText.caption.copyWith(
                          color: TokenColors.accentLight,
                          fontSize: 11,
                        ),
                      ),
                    ),
                  ),
              ],
            ),
          ),
          Text(
            amount,
            style: TokenText.bodyS.copyWith(
              color: entryClassOf(entry) == EntryClass.estimated
                  ? TokenColors.textMuted
                  : null,
            ),
          ),
        ],
      ),
    );
  }
}
