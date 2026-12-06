import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../stats/body_units.dart';
import '../train/weight_units.dart';
import 'entry_class.dart';
import 'log_date.dart';

final _number = NumberFormat.decimalPattern('en_AU');

/// A number as the app shows it: grouped, without a needless `.0`.
String shownNumber(num value) =>
    _number.format(value == value.roundToDouble() ? value.round() : value);

/// What an entry amounts to, in a few words: "320 kcal", "180 kcal burned",
/// "8,000 steps", "101.4 kg" or "120/80 mmHg". A reading in kg shows in the
/// [body] weight unit, as typed when it was typed in it (FR-MEAS-02).
String entryAmount(
  AppLocalizations l10n,
  Entry entry, {
  WeightUnit body = WeightUnit.kg,
}) {
  switch (entry.kind) {
    case EntryKind.food:
      final kcal = entry.food?.kcal;
      return kcal == null ? '' : l10n.logKcal(shownNumber(kcal.round()));
    case EntryKind.activity:
      final activity = entry.activity;
      final kcal = burnShown(activity);
      if (kcal != null) return l10n.logKcalBurned(shownNumber(kcal));
      final steps = activity?.steps;
      if (steps != null) return l10n.logSteps(shownNumber(steps));
      final minutes = activity?.durationMin;
      return minutes == null ? '' : l10n.logMinutes(shownNumber(minutes));
    case EntryKind.measurement:
      final measurement = entry.measurement;
      if (measurement == null) return '';
      final shown = readingIn(measurement, body);
      final value = shown.value;
      final value2 = measurement.value2;
      final unit = shown.unit ?? '';
      if (value == null) return measurement.text ?? '';
      final figure = value2 == null
          ? shownNumber(value)
          : '${shownNumber(value)}/${shownNumber(value2)}';
      return unit.isEmpty ? figure : '$figure $unit';
    case null:
      return '';
  }
}

/// The burn an activity entry shows, in whole kcal, or null when it has none
/// or it rounds to nothing: a day's activity whose device sent no active
/// burn then shows its steps rather than "0 kcal burned".
int? burnShown(EntryActivity? activity) {
  final kcal = activity?.activeKcal?.round();
  return kcal == null || kcal == 0 ? null : kcal;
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

/// A reading's value and unit as shown where body weight is in [body]
/// (FR-MEAS-02): a reading in kg shows in lb as typed when it was typed in
/// lb, else converted to 0.1; anything else as it is.
({num? value, String? unit}) readingIn(EntryMeasurement m, WeightUnit body) {
  if (m.unit != 'kg' || body == WeightUnit.kg) {
    return (value: m.value, unit: m.unit);
  }
  final entered = m.entered;
  if (entered != null && m.enteredUnit == 'lb') {
    return (value: entered, unit: 'lb');
  }
  final value = m.value;
  return (
    value: value == null ? null : (body.fromKg(value) * 10).round() / 10,
    unit: 'lb',
  );
}

/// One entry in a list: what it is, its time and provenance, and its amount.
/// Tapping it opens it to edit.
class EntryRow extends ConsumerWidget {
  const EntryRow({super.key, required this.entry, this.onTap});

  final Entry entry;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final time = shownTime(entry.time);
    final amount = entryAmount(
      l10n,
      entry,
      body: ref.watch(bodyWeightUnitProvider),
    );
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
