import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../../ui/segmented.dart';
import '../../ui/term_help.dart';
import 'exercise_library_screen.dart' show equipmentLabel;
import 'effort.dart';
import 'exercise_merge.dart';
import 'library_providers.dart';
import 'report_widgets.dart';
import 'set_edit_sheet.dart';
import 'set_quantities.dart';
import 'train_format.dart';
import 'unit_sheet.dart';
import 'weight_rules.dart';
import 'weight_units.dart';

/// How far back an exercise's page looks.
enum ExercisePeriod { threeMonths, year, all }

/// The exercise an address names: by id, or by name or alias in any case.
/// Ids that aren't in the library (an archived or merged exercise) are
/// fetched on their own.
final _exerciseProvider = FutureProvider.autoDispose
    .family<ExerciseItem?, String>((ref, wanted) async {
      final all = await ref.watch(exercisesProvider.future);
      final found = matching(all, wanted);
      if (found != null) return found;
      if (!_uuid.hasMatch(wanted)) return null;
      return ref.watch(apiProvider).training.getExercisesById(id: wanted);
    }, retry: (_, _) => null);

final _uuid = RegExp(
  r'^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$',
  caseSensitive: false,
);

final _reportProvider = FutureProvider.autoDispose
    .family<ExerciseReport, (String, ExercisePeriod)>((ref, args) {
      final (id, period) = args;
      final now = DateTime.now();
      final from = switch (period) {
        ExercisePeriod.threeMonths => DateTime(
          now.year,
          now.month - 3,
          now.day,
        ),
        ExercisePeriod.year => DateTime(now.year - 1, now.month, now.day),
        ExercisePeriod.all => null,
      };
      return ref
          .watch(apiProvider)
          .training
          .getTrainingReportsExercisesByExerciseId(
            exerciseId: id,
            from: from == null ? null : DateFormat('yyyy-MM-dd').format(from),
          );
    }, retry: (_, _) => null);

/// The exercise [wanted] names: by id, or by name or alias in any case.
@visibleForTesting
ExerciseItem? matching(List<ExerciseItem> all, String? wanted) {
  final key = wanted?.trim().toLowerCase();
  if (key == null || key.isEmpty) return null;
  for (final exercise in all) {
    if (exercise.id == wanted) return exercise;
  }
  for (final exercise in all) {
    if (exercise.name?.toLowerCase() == key ||
        (exercise.aliases ?? const []).any((a) => a.toLowerCase() == key)) {
      return exercise;
    }
  }
  return null;
}

/// An exercise's page (FR-TRN-47, D61): its records, each opening the set
/// that made it; the chart over time; and every session it was done in, with
/// its sets, each opening the set sheet (FR-TRN-48). Its settings are behind
/// the pencil, and Merge and Remove in the menu.
class ExerciseScreen extends ConsumerStatefulWidget {
  const ExerciseScreen({super.key, required this.exercise});

  /// The exercise's id, name or an alias.
  final String exercise;

  @override
  ConsumerState<ExerciseScreen> createState() => _ExerciseScreenState();
}

class _ExerciseScreenState extends ConsumerState<ExerciseScreen> {
  var _period = ExercisePeriod.all;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final exercise = ref.watch(_exerciseProvider(widget.exercise));
    final item = exercise.value;
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(item?.name ?? l10n.trainExercise),
          actions: [
            if (item != null && item.archivedAt == null) ...[
              IconButton(
                icon: const Icon(LucideIcons.pencil),
                tooltip: l10n.trainEditDetails,
                onPressed: () => _edit(item),
              ),
              PopupMenuButton<String>(
                icon: const Icon(LucideIcons.ellipsisVertical),
                tooltip: l10n.trainExerciseMenu,
                onSelected: (choice) => switch (choice) {
                  'edit' => _edit(item),
                  'merge' => _merge(item),
                  _ => _remove(item),
                },
                itemBuilder: (context) => [
                  PopupMenuItem(
                    value: 'edit',
                    child: Text(l10n.trainEditDetails),
                  ),
                  PopupMenuItem(
                    value: 'merge',
                    child: Text(l10n.trainMergeWithAnother),
                  ),
                  PopupMenuItem(
                    value: 'remove',
                    child: Text(
                      l10n.trainRemove,
                      style: const TextStyle(color: TokenColors.statusError),
                    ),
                  ),
                ],
              ),
            ],
          ],
        ),
        body: switch (exercise) {
          AsyncData(value: final item?) => _body(context, item),
          AsyncData() => Center(
            child: Text(l10n.trainNoHistory, style: reportMuted),
          ),
          AsyncError(:final error) => _Failed(
            error: error,
            retry: () => ref.invalidate(_exerciseProvider(widget.exercise)),
          ),
          _ => const Center(child: CircularProgressIndicator()),
        },
      ),
    );
  }

  Widget _body(BuildContext context, ExerciseItem item) {
    final l10n = AppLocalizations.of(context);
    final key = (item.id!, _period);
    final report = ref.watch(_reportProvider(key));
    final rule = WeightRule.parse(item.weightRule?.value);
    final quantities = quantitiesNamed([
      for (final r in item.records ?? const <ExerciseItemRecordsItem>[])
        r.value,
    ]);
    final weights = isWeightAndReps(quantities);
    final unit = WeightUnit.from(item.weightUnit) ?? WeightUnit.kg;
    return RefreshIndicator(
      onRefresh: () => ref.refresh(_reportProvider(key).future),
      child: ListView(
        padding: const EdgeInsets.fromLTRB(
          TokenSpace.s16,
          0,
          TokenSpace.s16,
          TokenSpace.s24,
        ).clearSystemBar(context),
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(4, 0, 4, TokenSpace.s12),
            child: Row(
              children: [
                Expanded(
                  child: Text(
                    [
                      equipmentLabel(l10n, item.equipment?.value),
                      if (weights) rule.title(l10n),
                      if (weights)
                        l10n.trainStepKg(
                          TrainFormat.load(item.weightStep),
                          unit.symbol(l10n),
                        ),
                    ].join(' · '),
                    style: reportMuted,
                  ),
                ),
                // The unit the exercise's weights are in (FR-TRN-49).
                if (weights)
                  WeightUnitChip(
                    exerciseId: item.id!,
                    exerciseName: item.name ?? '',
                    unit: unit,
                    onChanged: () async {
                      if (!mounted) return;
                      ref
                        ..invalidate(exercisesProvider)
                        ..invalidate(_exerciseProvider(widget.exercise))
                        ..invalidate(_reportProvider);
                    },
                  ),
              ],
            ),
          ),
          switch (report) {
            AsyncData(:final value) => _Report(
              report: value,
              item: item,
              quantities: quantities,
              period: _period,
              onPeriod: (p) => setState(() => _period = p),
              onChanged: () {
                if (mounted) ref.invalidate(_reportProvider(key));
              },
            ),
            AsyncError(:final error) => _Failed(
              error: error,
              retry: () => ref.invalidate(_reportProvider(key)),
            ),
            _ => const Padding(
              padding: EdgeInsets.all(TokenSpace.s24),
              child: Center(child: CircularProgressIndicator()),
            ),
          },
        ],
      ),
    );
  }

  Future<void> _edit(ExerciseItem item) async {
    await context.push(AppRoutes.trainExerciseEdit(item.id!));
    ref
      ..invalidate(exercisesProvider)
      ..invalidate(_exerciseProvider(widget.exercise));
  }

  Future<void> _merge(ExerciseItem item) async {
    final router = GoRouter.of(context);
    final kept = await startMerge(context, ref, item);
    if (kept == null || !mounted) return;
    ref.invalidate(_reportProvider);
    // This exercise may have been merged away: show the one kept.
    if (kept != item.id) {
      unawaited(router.pushReplacement(AppRoutes.trainExercise(kept)));
    }
  }

  Future<void> _remove(ExerciseItem item) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final router = GoRouter.of(context);
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.trainRemoveTitle),
        content: Text(l10n.trainRemoveBody),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: Text(l10n.cancel),
          ),
          TextButton(
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(l10n.trainRemove),
          ),
        ],
      ),
    );
    if (ok != true) return;
    try {
      await ref.read(apiProvider).training.deleteExercisesById(id: item.id!);
      ref
        ..invalidate(exercisesProvider)
        ..invalidate(exerciseSummariesProvider);
      router.pop();
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }
}

class _Failed extends StatelessWidget {
  const _Failed({required this.error, required this.retry});

  final Object error;
  final VoidCallback retry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Padding(
      padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
      child: Column(
        children: [
          ErrorMessage(ApiProblem.from(error).message(l10n)),
          TextButton(onPressed: retry, child: Text(l10n.tryAgain)),
        ],
      ),
    );
  }
}

final _day = DateFormat('d MMM');

String _date(String? iso) =>
    iso == null ? '' : _day.format(DateTime.parse(iso));

class _Report extends ConsumerWidget {
  const _Report({
    required this.report,
    required this.item,
    required this.quantities,
    required this.period,
    required this.onPeriod,
    required this.onChanged,
  });

  final ExerciseReport report;
  final ExerciseItem item;
  final Set<SetQuantity> quantities;
  final ExercisePeriod period;
  final ValueChanged<ExercisePeriod> onPeriod;

  /// A set was changed: the page loads again.
  final VoidCallback onChanged;

  Future<void> _openSet(
    BuildContext context,
    WidgetRef ref,
    String? workoutId,
    String? setId,
  ) async {
    if (workoutId == null || setId == null) return;
    final changed = await openSetEditor(
      context,
      ref,
      workoutId: workoutId,
      setId: setId,
      onOpenSession: () => context.push(AppRoutes.trainSessionView(workoutId)),
      onUndone: onChanged,
    );
    if (changed) {
      onChanged();
      ref.invalidate(exerciseSummariesProvider);
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final history = report.history ?? const <ExerciseSession>[];
    final records = report.records;
    final reps = records?.mostRepsAtLoad ?? const <RepsAtLoad>[];
    final weights = isWeightAndReps(quantities);
    // Records and volumes are worked out in kg and shown in the exercise's
    // unit; a record set typed in it shows as typed (FR-TRN-49).
    final unit =
        WeightUnit.from(report.weightUnit) ??
        WeightUnit.from(item.weightUnit) ??
        WeightUnit.kg;
    final symbol = unit.symbol(l10n);
    final heaviest = records?.heaviestSet;
    final counted = [
      for (final h in history)
        if ((h.volume ?? 0) > 0) h,
    ];
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (weights && records?.heaviestLoad != null) ...[
          GlassCard(
            hero: true,
            padding: const EdgeInsets.all(TokenSpace.s16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    _Record(
                      label: l10n.trainHeaviest,
                      value:
                          WeightUnit.from(heaviest?.enteredUnit) == unit &&
                              heaviest?.enteredAmount != null
                          ? TrainFormat.load(heaviest?.enteredAmount)
                          : WeightFormat.load(records?.heaviestLoad, unit),
                      unit: symbol,
                      on: records?.heaviestSet?.occurredOn,
                      onTap: () => _openSet(
                        context,
                        ref,
                        records?.heaviestSet?.workoutId,
                        records?.heaviestSet?.setId,
                      ),
                    ),
                    _Record(
                      label: l10n.trainBestE1rm,
                      value: WeightFormat.load(records?.bestE1rm, unit),
                      unit: symbol,
                      on: records?.bestE1rmSet?.occurredOn,
                      onTap: () => _openSet(
                        context,
                        ref,
                        records?.bestE1rmSet?.workoutId,
                        records?.bestE1rmSet?.setId,
                      ),
                    ),
                    _Record(
                      label: l10n.trainBestSession,
                      value: WeightFormat.volume(records?.bestVolume, unit),
                      unit: symbol,
                      on: records?.bestVolumeOn,
                      onTap: records?.bestVolumeWorkoutId == null
                          ? null
                          : () => context.push(
                              AppRoutes.trainSessionView(
                                records!.bestVolumeWorkoutId!,
                              ),
                            ),
                    ),
                  ],
                ),
                if ((report.stallWeeks ?? 0) > 0) ...[
                  const SizedBox(height: TokenSpace.s10),
                  Text(
                    l10n.trainStalledFor(report.stallWeeks!),
                    style: reportMuted.copyWith(
                      color: TokenColors.statusWarning,
                    ),
                  ),
                ],
              ],
            ),
          ),
          const SizedBox(height: TokenLayout.cardGap),
        ],
        if (weights && reps.isNotEmpty) ...[
          ReportCard(
            label: l10n.trainMostRepsLabel,
            children: [
              Wrap(
                spacing: TokenSpace.s8,
                runSpacing: TokenSpace.s8,
                children: [
                  for (final m in reps.take(6))
                    ActionChip(
                      label: Text(
                        '${TrainFormat.set(loadIn(m.load, unit), m.reps)} · '
                        '${_date(m.occurredOn)}',
                      ),
                      onPressed: m.setId == null
                          ? null
                          : () => _openSet(context, ref, m.workoutId, m.setId),
                    ),
                ],
              ),
            ],
          ),
          const SizedBox(height: TokenLayout.cardGap),
        ],
        if (weights)
          ReportCard(
            label: l10n.trainOverTime,
            children: [
              Segmented<ExercisePeriod>(
                semanticLabel: l10n.trainPeriodLabel,
                segments: [
                  (ExercisePeriod.threeMonths, l10n.trainPeriod3m),
                  (ExercisePeriod.year, l10n.trainPeriod1y),
                  (ExercisePeriod.all, l10n.trainPeriodAll),
                ],
                selected: period,
                onSelected: onPeriod,
              ),
              const SizedBox(height: TokenSpace.s12),
              if (counted.length > 1) ...[
                SizedBox(
                  height: 130,
                  child: Semantics(
                    label: l10n.trainChartSemantics(counted.length),
                    child: CustomPaint(
                      painter: LinesPainter([
                        [for (final h in counted) h.bestE1rm?.toDouble()],
                        [for (final h in counted) h.volume?.toDouble()],
                      ]),
                    ),
                  ),
                ),
                const SizedBox(height: TokenSpace.s4),
                Row(
                  children: [
                    Text(_date(counted.first.occurredOn), style: reportMuted),
                    const Spacer(),
                    Text(_date(counted.last.occurredOn), style: reportMuted),
                  ],
                ),
                const SizedBox(height: TokenSpace.s8),
                Wrap(
                  spacing: TokenSpace.s16,
                  runSpacing: TokenSpace.s4,
                  children: [
                    Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        const ChartKey(color: TokenColors.textPrimary),
                        const SizedBox(width: 6),
                        TermHelp(
                          term: l10n.trainE1rm,
                          meaning: l10n.termE1rmMeaning,
                          style: reportMuted,
                        ),
                      ],
                    ),
                    Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        const ChartKey(
                          color: TokenColors.accentLight,
                          dashed: true,
                        ),
                        const SizedBox(width: 6),
                        Text(l10n.trainVolume, style: reportMuted),
                      ],
                    ),
                  ],
                ),
              ] else
                Text(l10n.trainNoHistory, style: reportMuted),
            ],
          ),
        const SizedBox(height: TokenLayout.cardGap),
        Padding(
          padding: const EdgeInsets.fromLTRB(4, 0, 4, TokenSpace.s8),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              Expanded(
                child: SectionLabel(l10n.trainSessionsHeading(history.length)),
              ),
              if (history.isNotEmpty)
                Text(l10n.trainTapSetToChange, style: reportMuted),
            ],
          ),
        ),
        if (history.isEmpty)
          Text(l10n.trainNoHistory, style: reportMuted)
        else
          GlassCard(
            padding: const EdgeInsets.fromLTRB(14, 6, 14, 6),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                for (final (i, h) in history.reversed.indexed) ...[
                  if (i > 0) const ReportDivider(),
                  _SessionBlock(
                    session: h,
                    exercise: item.name ?? '',
                    previous: history.length - 2 - i >= 0
                        ? history[history.length - 2 - i]
                        : null,
                    quantities: quantities,
                    unit: item.unit,
                    weightUnit: unit,
                    records: records,
                    onOpenSession: h.workoutId == null
                        ? null
                        : () => context.push(
                            AppRoutes.trainSessionView(h.workoutId!),
                          ),
                    onSet: (set) => _openSet(context, ref, h.workoutId, set.id),
                  ),
                ],
              ],
            ),
          ),
      ],
    );
  }
}

/// A record: its label, figure and the date of the set that made it, which
/// opens that set.
class _Record extends StatelessWidget {
  const _Record({
    required this.label,
    required this.value,
    required this.unit,
    required this.on,
    required this.onTap,
  });

  final String label;
  final String value;

  /// "kg" or "lb".
  final String unit;
  final String? on;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    return Expanded(
      child: Semantics(
        button: onTap != null,
        child: InkWell(
          borderRadius: BorderRadius.circular(TokenRadius.chip),
          onTap: onTap,
          child: Padding(
            padding: const EdgeInsets.all(2),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  label.toUpperCase(),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TokenText.label.copyWith(
                    fontSize: 10,
                    color: TokenColors.textMuted,
                  ),
                ),
                const SizedBox(height: TokenSpace.s4),
                Text.rich(
                  TextSpan(
                    text: value,
                    style: TokenText.displayM,
                    children: [TextSpan(text: ' $unit', style: reportMuted)],
                  ),
                ),
                if (on != null) ...[
                  const SizedBox(height: 2),
                  Text(
                    '${_date(on)} ›',
                    style: reportMuted.copyWith(
                      color: TokenColors.accentLight,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ],
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// One session's work on the exercise: the date, the session and its week
/// (opening the session), the volume with its change, and every set as a
/// button that opens the set sheet.
class _SessionBlock extends ConsumerWidget {
  const _SessionBlock({
    required this.session,
    required this.exercise,
    required this.previous,
    required this.quantities,
    required this.unit,
    required this.weightUnit,
    required this.records,
    required this.onOpenSession,
    required this.onSet,
  });

  final ExerciseSession session;
  final String exercise;
  final ExerciseSession? previous;
  final Set<SetQuantity> quantities;
  final String? unit;

  /// The exercise's weight unit: volumes show in it, sets as typed.
  final WeightUnit weightUnit;
  final ExerciseRecords? records;
  final VoidCallback? onOpenSession;
  final ValueChanged<HistorySet> onSet;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final scale = ref.watch(effortScaleProvider);
    final l10n = AppLocalizations.of(context);
    final h = session;
    final on = h.occurredOn == null ? null : DateTime.parse(h.occurredOn!);
    final before = previous?.volume;
    final change = before == null || before == 0 || h.volume == null
        ? null
        : (h.volume! - before) / before * 100;
    final recordSets = {
      records?.heaviestSet?.setId,
      records?.bestE1rmSet?.setId,
    }..remove(null);
    final weights = isWeightAndReps(quantities);
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          InkWell(
            onTap: onOpenSession,
            borderRadius: BorderRadius.circular(TokenRadius.chip),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                SizedBox(
                  width: 40,
                  child: Column(
                    children: [
                      Text(
                        on == null ? '' : DateFormat('d').format(on),
                        style: TokenText.title.copyWith(height: 1.1),
                      ),
                      Text(
                        on == null
                            ? ''
                            : DateFormat('MMM').format(on).toUpperCase(),
                        style: TokenText.label.copyWith(
                          fontSize: 10,
                          color: TokenColors.textMuted,
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(width: TokenSpace.s12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        [
                          h.sessionName ?? '',
                          if (h.weekNo != null) l10n.trainWeekShort(h.weekNo!),
                        ].join(' · '),
                        style: reportFigure,
                      ),
                      if (weights)
                        Text.rich(
                          TextSpan(
                            text:
                                '${WeightFormat.volume(h.volume, weightUnit)} '
                                '${weightUnit.symbol(l10n)}',
                            style: reportMuted,
                            children: [
                              if (change != null)
                                TextSpan(
                                  text: '  ${changeText(change)}',
                                  style: TextStyle(
                                    fontWeight: FontWeight.w600,
                                    color: change >= 0
                                        ? TokenColors.accentLight
                                        : TokenColors.statusWarning,
                                  ),
                                ),
                            ],
                          ),
                        ),
                    ],
                  ),
                ),
                if (onOpenSession != null)
                  const Icon(
                    LucideIcons.chevronRight,
                    size: 16,
                    color: TokenColors.textMuted,
                  ),
              ],
            ),
          ),
          const SizedBox(height: TokenSpace.s10),
          Wrap(
            spacing: TokenSpace.s8,
            runSpacing: TokenSpace.s8,
            children: [
              for (final set in h.sets ?? const <HistorySet>[])
                _SetButton(
                  set: set,
                  exercise: exercise,
                  text: Effort.withFigures(
                    l10n,
                    scale,
                    setSummary(
                      l10n,
                      quantities,
                      load: typedOf(set.toJson()).amount,
                      loadUnit: typedOf(set.toJson()).unit == weightUnit
                          ? null
                          : typedOf(set.toJson()).unit.symbol(l10n),
                      reps: set.reps,
                      seconds: set.durationSeconds,
                      meters: set.distanceMeters,
                      count: set.count,
                      value: set.value,
                      unit: unit,
                    ),
                    set.rpe,
                  ),
                  record: recordSets.contains(set.id),
                  onTap: set.id == null ? null : () => onSet(set),
                ),
            ],
          ),
        ],
      ),
    );
  }
}

/// A set as a button (FR-TRN-48): its number, then its figures. A warm-up
/// is muted; a record set has an `accent.light` edge and a star.
class _SetButton extends StatelessWidget {
  const _SetButton({
    required this.set,
    required this.exercise,
    required this.text,
    required this.record,
    required this.onTap,
  });

  final HistorySet set;
  final String exercise;
  final String text;
  final bool record;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final warmUp = set.kind?.value == 'WARMUP';
    return Semantics(
      button: true,
      excludeSemantics: true,
      label: l10n.trainEditSetSemantics(set.setNo ?? 0, exercise, text),
      child: Material(
        color: TokenColors.surfacePill,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(TokenRadius.chip),
          side: BorderSide(
            color: record
                ? TokenColors.accentLight.withValues(alpha: 0.6)
                : TokenColors.borderGlass,
          ),
        ),
        child: InkWell(
          borderRadius: BorderRadius.circular(TokenRadius.chip),
          onTap: onTap,
          child: ConstrainedBox(
            constraints: const BoxConstraints(
              minHeight: TokenLayout.minTouchTarget - 4,
            ),
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 11),
              child: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  Text(
                    warmUp ? 'W' : '${set.setNo ?? ''}',
                    style: TokenText.caption.copyWith(
                      fontSize: 11,
                      fontWeight: FontWeight.w600,
                      color: TokenColors.textMuted,
                    ),
                  ),
                  const SizedBox(width: 6),
                  Text(
                    text,
                    style: TokenText.bodyS.copyWith(
                      fontWeight: FontWeight.w600,
                      fontFeatures: const [FontFeature.tabularFigures()],
                      color: warmUp
                          ? TokenColors.textMuted
                          : TokenColors.textPrimary,
                    ),
                  ),
                  if (record) ...[
                    const SizedBox(width: 4),
                    const Icon(
                      LucideIcons.star,
                      size: 11,
                      color: TokenColors.accentLight,
                    ),
                  ],
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}
