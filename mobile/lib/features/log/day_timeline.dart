import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import 'entry_class.dart';
import 'entry_view.dart';

/// The order classes are grouped and filtered in.
const _classOrder = [
  EntryClass.caloriesIn,
  EntryClass.caloriesOut,
  EntryClass.estimated,
  EntryClass.other,
];

/// The day view's timeline (NFR-UX-09, DESIGN.md §6 `ClassFilter`):
/// filter chips by class with their counts, and a switch between the
/// entries by time and grouped by class, each group with its total.
class DayTimeline extends StatefulWidget {
  const DayTimeline({super.key, required this.entries, required this.onEdit});

  /// The day's entries, in time order.
  final List<Entry> entries;

  final ValueChanged<Entry> onEdit;

  @override
  State<DayTimeline> createState() => _DayTimelineState();
}

class _DayTimelineState extends State<DayTimeline> {
  /// The class shown, or null for all.
  EntryClass? _filter;

  bool _grouped = false;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final entries = widget.entries;
    final counts = <EntryClass, int>{
      for (final c in _classOrder)
        c: entries.where((e) => entryClassOf(e) == c).length,
    };
    // A filter on a class that has emptied (say, after a delete) lets go.
    final filter = (counts[_filter] ?? 0) > 0 ? _filter : null;
    final shown = filter == null
        ? entries
        : entries.where((e) => entryClassOf(e) == filter).toList();

    Widget card(List<Entry> list) => GlassCard(
      padding: const EdgeInsets.symmetric(
        horizontal: TokenSpace.s16,
        vertical: TokenSpace.s4,
      ),
      child: Column(
        children: [
          for (final entry in list)
            EntryRow(entry: entry, onTap: () => widget.onEdit(entry)),
        ],
      ),
    );

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            Expanded(
              child: SingleChildScrollView(
                scrollDirection: Axis.horizontal,
                child: Row(
                  children: [
                    _chip(
                      label: l10n.dayFilterAll,
                      count: entries.length,
                      selected: filter == null,
                      color: TokenColors.accentLight,
                      onTap: () => setState(() => _filter = null),
                    ),
                    for (final c in _classOrder)
                      if (counts[c]! > 0)
                        _chip(
                          label: _filterLabel(l10n, c),
                          count: counts[c]!,
                          selected: filter == c,
                          color: c.color,
                          onTap: () =>
                              setState(() => _filter = filter == c ? null : c),
                        ),
                  ],
                ),
              ),
            ),
            IconButton(
              tooltip: _grouped ? l10n.dayByTime : l10n.dayByClass,
              onPressed: () => setState(() => _grouped = !_grouped),
              icon: Icon(
                _grouped ? LucideIcons.clock : LucideIcons.layers,
                size: 20,
                color: TokenColors.textMuted,
              ),
            ),
          ],
        ),
        const SizedBox(height: TokenSpace.s8),
        if (!_grouped)
          card(shown)
        else
          for (final c in _classOrder)
            if (filter == null || filter == c)
              if (shown.where((e) => entryClassOf(e) == c).toList()
                  case final group when group.isNotEmpty) ...[
                Row(
                  children: [
                    EntryClassBadge(
                      entryClass: c,
                      icon: _classIcon(c),
                      size: 20,
                    ),
                    const SizedBox(width: TokenSpace.s8),
                    Expanded(child: SectionLabel(c.label(l10n))),
                    Text(
                      _groupTotal(l10n, c, group),
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                        fontFeatures: const [FontFeature.tabularFigures()],
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: TokenSpace.s8),
                card(group),
                const SizedBox(height: TokenLayout.cardGap),
              ],
      ],
    );
  }

  Widget _chip({
    required String label,
    required int count,
    required bool selected,
    required Color color,
    required VoidCallback onTap,
  }) {
    final l10n = AppLocalizations.of(context);
    return Padding(
      padding: const EdgeInsetsDirectional.only(end: TokenSpace.s8),
      child: FilterChip(
        label: Text(
          l10n.dayFilterCount(label, count),
          style: TokenText.caption.copyWith(
            fontWeight: FontWeight.w600,
            color: selected ? color : TokenColors.textPrimary,
          ),
        ),
        selected: selected,
        showCheckmark: false,
        onSelected: (_) => onTap(),
        selectedColor: color.withValues(alpha: 0.14),
        backgroundColor: TokenColors.surfacePill,
        side: BorderSide(
          color: selected
              ? color.withValues(alpha: 0.5)
              : TokenColors.borderGlass,
        ),
        shape: const StadiumBorder(),
      ),
    );
  }

  static String _filterLabel(AppLocalizations l10n, EntryClass c) =>
      switch (c) {
        EntryClass.caloriesIn => l10n.dayFilterIn,
        EntryClass.caloriesOut => l10n.dayFilterOut,
        EntryClass.estimated => l10n.dayFilterEstimated,
        EntryClass.other => l10n.dayFilterOther,
      };

  static IconData _classIcon(EntryClass c) => switch (c) {
    EntryClass.caloriesIn => LucideIcons.utensils,
    EntryClass.caloriesOut => LucideIcons.flame,
    EntryClass.estimated => LucideIcons.history,
    EntryClass.other => LucideIcons.ruler,
  };

  /// A group's total: kcal eaten, kcal burned, the count of estimates with
  /// their net kcal, or the count of other entries.
  static String _groupTotal(
    AppLocalizations l10n,
    EntryClass c,
    List<Entry> group,
  ) {
    num eaten(Iterable<Entry> list) => list
        .where((e) => e.kind == EntryKind.food && e.excluded != true)
        .fold<num>(0, (sum, e) => sum + (e.food?.kcal ?? 0));
    num burned(Iterable<Entry> list) => list
        .where((e) => e.kind == EntryKind.activity && e.excluded != true)
        .fold<num>(0, (sum, e) => sum + (e.activity?.activeKcal ?? 0));
    return switch (c) {
      EntryClass.caloriesIn => l10n.dayGroupIn(
        shownNumber(eaten(group).round()),
      ),
      EntryClass.caloriesOut => l10n.dayGroupOut(
        shownNumber(burned(group).round()),
      ),
      EntryClass.estimated => [
        l10n.dayGroupEstimated(group.length),
        if (eaten(group) > 0)
          l10n.dayGroupIn(shownNumber(eaten(group).round())),
        if (burned(group) > 0)
          l10n.dayGroupOut(shownNumber(burned(group).round())),
      ].join(' · '),
      EntryClass.other => l10n.dayGroupEntries(group.length),
    };
  }
}
