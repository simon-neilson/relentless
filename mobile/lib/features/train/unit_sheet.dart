import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import 'library_providers.dart';
import 'weight_units.dart';

/// The small "kg" chip beside an exercise's weights: tapped, it changes the
/// unit the exercise's weights are in (FR-TRN-49).
class WeightUnitChip extends ConsumerWidget {
  const WeightUnitChip({
    super.key,
    required this.exerciseId,
    required this.exerciseName,
    required this.unit,
    this.onChanged,
  });

  final String exerciseId;
  final String exerciseName;

  /// The unit the exercise's weights are in now.
  final WeightUnit unit;

  /// After the unit changed, or its earlier sets were relabelled or put back.
  final Future<void> Function()? onChanged;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      button: true,
      label: l10n.trainWeightUnitSemantics(unit.symbol(l10n)),
      excludeSemantics: true,
      child: ActionChip(
        key: const ValueKey('weightUnitChip'),
        avatar: const Icon(LucideIcons.arrowLeftRight, size: 14),
        label: Text(unit.symbol(l10n)),
        labelPadding: const EdgeInsets.symmetric(horizontal: 2),
        visualDensity: VisualDensity.compact,
        onPressed: () => changeExerciseUnit(
          context,
          ref,
          exerciseId: exerciseId,
          exerciseName: exerciseName,
          current: unit,
          onChanged: onChanged,
        ),
      ),
    );
  }
}

/// What the unit sheet offers: the gym default, or one of its own.
enum _Choice { byDefault, kg, lb }

/// Asks which unit [exerciseId]'s weights are in, saves it, and when the
/// unit changes and earlier sets were logged in the old one, asks whether
/// they were really in the new one too (D63 point 4). "They were kg" leaves
/// them; the other relabels them, with Undo. Nothing is converted.
Future<void> changeExerciseUnit(
  BuildContext context,
  WidgetRef ref, {
  required String exerciseId,
  required String exerciseName,
  required WeightUnit current,
  Future<void> Function()? onChanged,
}) async {
  final l10n = AppLocalizations.of(context);
  final messenger = ScaffoldMessenger.of(context);
  final gymDefault = ref.read(gymWeightUnitProvider);
  final items = await ref.read(exercisesProvider.future);
  final own = WeightUnit.from(
    items.where((e) => e.id == exerciseId).firstOrNull?.ownWeightUnit,
  );
  if (!context.mounted) return;
  final selected = switch (own) {
    null => _Choice.byDefault,
    WeightUnit.kg => _Choice.kg,
    WeightUnit.lb => _Choice.lb,
  };
  final picked = await showAppSheet<_Choice>(
    context: context,
    backgroundColor: TokenColors.bgBase,
    builder: (context) => _UnitSheet(
      exerciseName: exerciseName,
      gymDefault: gymDefault,
      selected: selected,
    ),
  );
  if (picked == null || picked == selected || !context.mounted) return;
  final api = ref.read(apiProvider).training;
  // The page that opened the sheet may be gone by the time Undo is tapped.
  final container = ProviderScope.containerOf(context, listen: false);
  try {
    final saved = await api.patchExercisesById(
      id: exerciseId,
      body: UpdateExerciseRequest(
        weightUnit: switch (picked) {
          _Choice.byDefault => UpdateExerciseRequestWeightUnit.default2,
          _Choice.kg => UpdateExerciseRequestWeightUnit.kg,
          _Choice.lb => UpdateExerciseRequestWeightUnit.lb,
        },
      ),
    );
    container.invalidate(exercisesProvider);
    if (!context.mounted) return;
    await askAboutEarlierSets(
      context,
      ref,
      exerciseId: exerciseId,
      exerciseName: exerciseName,
      from: current,
      to: WeightUnit.from(saved.weightUnit) ?? current,
      onChanged: onChanged,
    );
  } on Object catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
  }
}

/// After [exerciseId]'s unit changed from [from] to [to]: when sets were
/// logged in [from], asks whether they were really in [to] (D63 point 4).
/// "They were kg" leaves them; the other relabels them, with Undo. Nothing
/// is converted.
Future<void> askAboutEarlierSets(
  BuildContext context,
  WidgetRef ref, {
  required String exerciseId,
  required String exerciseName,
  required WeightUnit from,
  required WeightUnit to,
  Future<void> Function()? onChanged,
}) async {
  final l10n = AppLocalizations.of(context);
  final messenger = ScaffoldMessenger.of(context);
  final api = ref.read(apiProvider).training;
  try {
    if (to == from) {
      await onChanged?.call();
      return;
    }
    final report = await api.getTrainingReportsExercisesByExerciseId(
      exerciseId: exerciseId,
    );
    final earlier =
        (from == WeightUnit.kg ? report.setsInKg : report.setsInLb) ?? 0;
    if (earlier == 0 || !context.mounted) {
      await onChanged?.call();
      messenger.showSnackBar(
        SnackBar(
          content: Text(l10n.trainUnitNow(exerciseName, to.symbol(l10n))),
        ),
      );
      return;
    }
    final relabel = await _askRelabel(
      context,
      l10n,
      earlier: earlier,
      exerciseName: exerciseName,
      from: from,
      to: to,
    );
    if (relabel != true) {
      await onChanged?.call();
      messenger.showSnackBar(
        SnackBar(
          content: Text(l10n.trainUnitNow(exerciseName, to.symbol(l10n))),
        ),
      );
      return;
    }
    final done = await api.postExercisesByIdRelabelSets(
      id: exerciseId,
      body: RelabelSetsRequest(unit: RelabelSetsRequestUnit.fromJson(to.json)),
    );
    await onChanged?.call();
    final ids = done.setIds ?? const <String>[];
    messenger.showSnackBar(
      SnackBar(
        content: Text(l10n.trainSetsRelabelled(ids.length, to.symbol(l10n))),
        action: ids.isEmpty
            ? null
            : SnackBarAction(
                label: l10n.logUndo,
                onPressed: () => _undoRelabel(
                  api,
                  messenger,
                  l10n,
                  exerciseId: exerciseId,
                  from: from,
                  ids: ids,
                  onChanged: onChanged,
                ),
              ),
      ),
    );
  } on Object catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
  }
}

/// Whether the earlier sets were really in [to]; null if dismissed.
Future<bool?> _askRelabel(
  BuildContext context,
  AppLocalizations l10n, {
  required int earlier,
  required String exerciseName,
  required WeightUnit from,
  required WeightUnit to,
}) => showDialog<bool>(
  context: context,
  builder: (context) => AlertDialog(
    title: Text(l10n.trainEarlierSetsTitle),
    content: Text(
      l10n.trainEarlierSetsBody(earlier, exerciseName, from.symbol(l10n)),
    ),
    actions: [
      TextButton(
        key: const ValueKey('earlierSetsRelabel'),
        onPressed: () => Navigator.of(context).pop(true),
        child: Text(l10n.trainEarlierSetsRelabel(to.symbol(l10n))),
      ),
      TextButton(
        key: const ValueKey('earlierSetsKeep'),
        onPressed: () => Navigator.of(context).pop(false),
        child: Text(l10n.trainEarlierSetsKeep(from.symbol(l10n))),
      ),
    ],
  ),
);

/// Puts the relabelled sets back in [from].
Future<void> _undoRelabel(
  TrainingClient api,
  ScaffoldMessengerState messenger,
  AppLocalizations l10n, {
  required String exerciseId,
  required WeightUnit from,
  required List<String> ids,
  required Future<void> Function()? onChanged,
}) async {
  try {
    await api.postExercisesByIdRelabelSets(
      id: exerciseId,
      body: RelabelSetsRequest(
        unit: RelabelSetsRequestUnit.fromJson(from.json),
        setIds: ids,
      ),
    );
    await onChanged?.call();
  } on Object catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
  }
}

class _UnitSheet extends StatelessWidget {
  const _UnitSheet({
    required this.exerciseName,
    required this.gymDefault,
    required this.selected,
  });

  final String exerciseName;
  final WeightUnit gymDefault;
  final _Choice selected;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    Widget option(_Choice choice, String label) => ListTile(
      key: ValueKey('unit-${choice.name}'),
      title: Text(label),
      trailing: choice == selected
          ? const Icon(LucideIcons.check, color: TokenColors.accentLight)
          : null,
      selected: choice == selected,
      onTap: () => Navigator.of(context).pop(choice),
    );
    return SafeArea(
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(
              TokenLayout.screenPaddingX,
              TokenSpace.s16,
              TokenLayout.screenPaddingX,
              TokenSpace.s8,
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Semantics(
                  header: true,
                  child: Text(
                    l10n.trainUnitSheetTitle(exerciseName),
                    style: TokenText.title,
                  ),
                ),
                const SizedBox(height: TokenSpace.s4),
                Text(
                  l10n.trainUnitSheetBody,
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              ],
            ),
          ),
          option(
            _Choice.byDefault,
            l10n.trainUnitDefault(gymDefault.symbol(l10n)),
          ),
          option(_Choice.kg, l10n.trainUnitKgLong),
          option(_Choice.lb, l10n.trainUnitLbLong),
        ],
      ),
    );
  }
}
