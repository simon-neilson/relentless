import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import 'entry_class.dart';
import 'log_date.dart';

final _number = NumberFormat.decimalPattern('en_AU');

/// A number as the app shows it: grouped, without a needless `.0`.
String shownNumber(num value) =>
    _number.format(value == value.roundToDouble() ? value.round() : value);

/// What an entry amounts to, in a few words: "320 kcal", "180 kcal burned",
/// "8,000 steps", "101.4 kg" or "120/80 mmHg".
String entryAmount(AppLocalizations l10n, Entry entry) {
  switch (entry.kind) {
    case EntryKind.food:
      final kcal = entry.food?.kcal;
      return kcal == null ? '' : l10n.logKcal(shownNumber(kcal.round()));
    case EntryKind.activity:
      final activity = entry.activity;
      final kcal = activity?.activeKcal;
      if (kcal != null) return l10n.logKcalBurned(shownNumber(kcal.round()));
      final steps = activity?.steps;
      if (steps != null) return l10n.logSteps(shownNumber(steps));
      final minutes = activity?.durationMin;
      return minutes == null ? '' : l10n.logMinutes(shownNumber(minutes));
    case EntryKind.measurement:
      final measurement = entry.measurement;
      if (measurement == null) return '';
      final value = measurement.value;
      final value2 = measurement.value2;
      final unit = measurement.unit ?? '';
      if (value == null) return measurement.text ?? '';
      final shown = value2 == null
          ? shownNumber(value)
          : '${shownNumber(value)}/${shownNumber(value2)}';
      return unit.isEmpty ? shown : '$shown $unit';
    case null:
      return '';
  }
}

/// How sure the numbers are (FR-FOOD-01, FR-BACK-03), in an icon and in
/// words, so colour is never the only signal. Measurements have none.
class ProvenanceBadge extends StatelessWidget {
  const ProvenanceBadge(this.provenance, {super.key});

  final EntryProvenance? provenance;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final (icon, label, color) = switch (provenance) {
      EntryProvenance.precise => (
        LucideIcons.circleCheck,
        l10n.logPrecise,
        TokenColors.accentLight,
      ),
      EntryProvenance.estimated => (
        LucideIcons.sparkles,
        l10n.logEstimated,
        TokenColors.textMuted,
      ),
      EntryProvenance.reconstructed => (
        LucideIcons.history,
        l10n.logReconstructed,
        TokenColors.statusWarning,
      ),
      null => (null, null, null),
    };
    if (label == null) return const SizedBox.shrink();
    return Container(
      padding: const EdgeInsets.symmetric(
        horizontal: TokenSpace.s8,
        vertical: 2,
      ),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(TokenRadius.pill),
        border: Border.all(color: color!.withValues(alpha: 0.5)),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(icon, size: 12, color: color),
          const SizedBox(width: TokenSpace.s4),
          Text(label, style: TokenText.caption.copyWith(color: color)),
        ],
      ),
    );
  }
}

/// One entry in a list: what it is, its time and provenance, and its amount.
/// Tapping it opens it to edit.
class EntryRow extends StatelessWidget {
  const EntryRow({super.key, required this.entry, this.onTap});

  final Entry entry;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final time = shownTime(entry.time);
    final amount = entryAmount(l10n, entry);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final estimated = entryClassOf(entry) == EntryClass.estimated;
    return InkWell(
      onTap: onTap,
      borderRadius: BorderRadius.circular(TokenRadius.chip),
      child: ConstrainedBox(
        constraints: const BoxConstraints(
          minHeight: TokenLayout.minTouchTarget,
        ),
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
          child: Row(
            children: [
              EntryKindChip(entry: entry),
              const SizedBox(width: TokenSpace.s12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      entry.description ?? '',
                      style: TokenText.bodyS.copyWith(
                        decoration: entry.excluded == true
                            ? TextDecoration.lineThrough
                            : null,
                      ),
                    ),
                    const SizedBox(height: TokenSpace.s4),
                    Wrap(
                      spacing: TokenSpace.s8,
                      runSpacing: TokenSpace.s4,
                      crossAxisAlignment: WrapCrossAlignment.center,
                      children: [
                        if (time != null) Text(time, style: muted),
                        ProvenanceBadge(entry.provenance),
                        if (estimated &&
                            entry.provenance != EntryProvenance.reconstructed)
                          Text(l10n.entryClassEstimated, style: muted),
                      ],
                    ),
                  ],
                ),
              ),
              if (amount.isNotEmpty) ...[
                const SizedBox(width: TokenSpace.s8),
                Text(
                  amount,
                  style: TokenText.bodyS.copyWith(
                    fontWeight: FontWeight.w600,
                    color: estimated ? TokenColors.textMuted : null,
                    fontFeatures: const [FontFeature.tabularFigures()],
                  ),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}
