import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/gradient_button.dart';
import '../../ui/segmented.dart';
import 'effort.dart';
import 'library_providers.dart';
import 'quantity_controls.dart';
import 'set_quantities.dart';
import 'stepper_field.dart';
import 'train_format.dart';
import 'weight_rules.dart';
import 'weight_units.dart';

/// What came of the set sheet (FR-TRN-48).
sealed class SetEdit {
  const SetEdit();
}

/// The set was changed, deleted or moved: the session as it is now, what to
/// say, and how to put it back.
final class SetChanged extends SetEdit {
  const SetChanged(this.view, this.message, this.undo);

  final WorkoutView view;
  final String message;
  final Future<void> Function() undo;
}

/// "Open the whole session" was tapped.
final class OpenSession extends SetEdit {
  const OpenSession();
}

/// Opens the set sheet for a finished session's set. Null when nothing
/// changed. [workoutId] is the session's; [canOpenSession] offers "Open the
/// whole session", for a sheet opened from outside it.
Future<SetEdit?> editSet(
  BuildContext context, {
  required String workoutId,
  required ExerciseView exercise,
  required SetView set,
  String? where,
  bool canOpenSession = false,
}) => showAppSheet<SetEdit>(
  context: context,
  isScrollControlled: true,
  useSafeArea: true,
  builder: (_) => SetEditSheet(
    workoutId: workoutId,
    exercise: exercise,
    set: set,
    where: where,
    canOpenSession: canOpenSession,
  ),
);

/// Opens the set sheet for set [setId] of session [workoutId], wherever the
/// set is shown (FR-TRN-48), and offers Undo once it's changed. Returns true
/// when the set changed; [onOpenSession] runs for "Open the whole session",
/// and [onUndone] once an Undo has put the set back.
Future<bool> openSetEditor(
  BuildContext context,
  WidgetRef ref, {
  required String workoutId,
  required String setId,
  VoidCallback? onOpenSession,
  VoidCallback? onUndone,
}) async {
  final l10n = AppLocalizations.of(context);
  final messenger = ScaffoldMessenger.of(context);
  final WorkoutView view;
  try {
    view = await ref.read(apiProvider).training.getWorkoutsById(id: workoutId);
  } on Object catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
    return false;
  }
  if (!context.mounted) return false;
  for (final exercise in view.exercises) {
    for (final set in exercise.sets) {
      if (set.id != setId) continue;
      final result = await editSet(
        context,
        workoutId: workoutId,
        exercise: exercise,
        set: set,
        where: whereSetWasDone(context, view),
        canOpenSession: onOpenSession != null,
      );
      if (result is OpenSession) onOpenSession?.call();
      if (result is SetChanged) {
        showSetUndo(messenger, l10n, result, onUndone: onUndone ?? () {});
        return true;
      }
      return false;
    }
  }
  return false;
}

/// Says what changed, with Undo (FR-HIST-02). [onUndone] runs once it's
/// put back, to refresh what shows the set.
void showSetUndo(
  ScaffoldMessengerState messenger,
  AppLocalizations l10n,
  SetChanged changed, {
  required VoidCallback onUndone,
}) {
  messenger.showSnackBar(
    SnackBar(
      content: Text(changed.message),
      persist: false,
      action: SnackBarAction(
        label: l10n.logUndo,
        onPressed: () async {
          try {
            await changed.undo();
            onUndone();
          } on Object catch (error) {
            messenger.showSnackBar(
              SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
            );
          }
        },
      ),
    ),
  );
}

/// "Tue 24 Nov · Push · week 3": the day and session a set was done in.
String whereSetWasDone(BuildContext context, WorkoutView view) {
  final l10n = AppLocalizations.of(context);
  final day = view.occurredOn == null
      ? null
      : DateFormat('EEE d MMM').format(DateTime.parse(view.occurredOn!));
  return [
    ?day,
    if ((view.name ?? '').isNotEmpty) view.name!,
    if (view.weekNo != null) l10n.trainWeekShort(view.weekNo!),
  ].join(' · ');
}

/// Fixes a set of a finished session (FR-TRN-25, FR-TRN-48): its figures,
/// with the live session's steppers, and its kind; deletes it; or moves the
/// session's sets of the exercise to the right one. The server works out the
/// session's volume, records and calories again.
class SetEditSheet extends ConsumerStatefulWidget {
  const SetEditSheet({
    super.key,
    required this.workoutId,
    required this.exercise,
    required this.set,
    this.where,
    this.canOpenSession = false,
  });

  final String workoutId;
  final ExerciseView exercise;
  final SetView set;

  /// The day and session, under the title.
  final String? where;
  final bool canOpenSession;

  @override
  ConsumerState<SetEditSheet> createState() => _SetEditSheetState();
}

class _SetEditSheetState extends ConsumerState<SetEditSheet> {
  // Read once, so an Undo after the sheet has closed can still reach it.
  late final TrainingClient _api;

  @override
  void initState() {
    super.initState();
    _api = ref.read(apiProvider).training;
  }

  // The weight as typed, and the unit it was typed in (FR-TRN-49).
  late final _typed = typedOf(widget.set.toJson());
  late num _load = _typed.amount ?? 0;
  late WeightUnit _unit = _typed.unit;
  late int _reps = widget.set.reps ?? 0;
  late int? _seconds = widget.set.durationSeconds;
  late num? _meters = widget.set.distanceMeters;
  late int? _count = widget.set.count;
  late num? _value = widget.set.value;
  late String _kind = widget.set.kind?.value ?? 'WORKING';
  late num? _rpe = widget.set.rpe;
  late final _quantities = quantitiesOf(widget.exercise);
  bool _busy = false;
  Object? _error;

  /// The exercise's step, which is in its unit; in the other unit, the
  /// usual one there.
  num get _step {
    final step = widget.exercise.weightStep ?? 2.5;
    if (_unit == unitOf(widget.exercise)) return step;
    return _unit == WeightUnit.lb ? 5 : 2.5;
  }

  void _stepLoad(int direction) => _setLoad(_load + direction * _step);

  void _setLoad(num load) =>
      setState(() => _load = (load < 0 ? 0 : (load * 100).round() / 100));

  void _setReps(int reps) => setState(() => _reps = reps < 0 ? 0 : reps);

  /// Whether nothing on the sheet differs from the set as it was.
  bool get _unchanged {
    final set = widget.set;
    final q = _quantities;
    final weight = q.contains(SetQuantity.weight);
    final relabelled = weight && _unit != _typed.unit;
    return (!weight || (_load == _typed.amount && !relabelled)) &&
        (!q.contains(SetQuantity.reps) || _reps == set.reps) &&
        _seconds == set.durationSeconds &&
        _meters == set.distanceMeters &&
        _count == set.count &&
        _value == set.value &&
        _rpe == set.rpe &&
        _kind == (set.kind?.value ?? 'WORKING');
  }

  /// The changes, and only what the exercise records (FR-TRN-40).
  UpdateSetRequest _changes() {
    final set = widget.set;
    final q = _quantities;
    final weight = q.contains(SetQuantity.weight);
    final relabelled = weight && _unit != _typed.unit;
    return UpdateSetRequest(
      // A new unit alone relabels the set: the number stays.
      loadEntered: weight && _load != _typed.amount ? _load : null,
      unit: relabelled ? UpdateSetRequestUnit.fromJson(_unit.json) : null,
      reps: q.contains(SetQuantity.reps) ? _reps : null,
      durationSeconds: q.contains(SetQuantity.time) ? _seconds : null,
      distanceMeters: q.contains(SetQuantity.distance) ? _meters : null,
      count: q.contains(SetQuantity.count) ? _count : null,
      value: q.contains(SetQuantity.number) ? _value : null,
      rpe: _rpe == set.rpe ? null : _rpe,
      clearRpe: _rpe == null && set.rpe != null ? true : null,
      kind: _kind == (set.kind?.value ?? 'WORKING')
          ? null
          : UpdateSetRequestKind.fromJson(_kind),
      // Changed on another device since this copy: refused, and said so
      // (FR-SYNC-05).
      expectedVersion: set.version,
    );
  }

  Future<void> _save() async {
    if (_unchanged) {
      Navigator.of(context).pop();
      return;
    }
    await _run(
      () => _api.patchSetsById(id: widget.set.id!, body: _changes()),
      AppLocalizations.of(context).trainSetSaved,
      _restore,
    );
  }

  /// Puts the set back as it was before this sheet changed it.
  Future<void> _restore() async {
    final set = widget.set;
    await _api.patchSetsById(
      id: set.id!,
      body: UpdateSetRequest(
        loadEntered: _typed.amount,
        unit: UpdateSetRequestUnit.fromJson(_typed.unit.json),
        reps: set.reps,
        durationSeconds: set.durationSeconds,
        distanceMeters: set.distanceMeters,
        count: set.count,
        value: set.value,
        rpe: set.rpe,
        clearRpe: set.rpe == null ? true : null,
        kind: set.kind == null
            ? null
            : UpdateSetRequestKind.fromJson(set.kind!.value),
      ),
    );
  }

  /// Logs a deleted set again, with its id, figures and time.
  Future<void> _relog() async {
    final set = widget.set;
    await _api.postWorkoutsByIdSets(
      id: widget.workoutId,
      body: LogSetRequest(
        id: set.id,
        workoutExerciseId: widget.exercise.id!,
        setNo: set.setNo,
        kind: set.kind == null
            ? null
            : LogSetRequestKind.fromJson(set.kind!.value),
        loadEntered: _typed.amount,
        unit: LogSetRequestUnit.fromJson(_typed.unit.json),
        reps: set.reps,
        durationSeconds: set.durationSeconds,
        distanceMeters: set.distanceMeters,
        count: set.count,
        value: set.value,
        completedAt: set.completedAt,
        restSecondsActual: set.restSeconds,
        rpe: set.rpe,
        notes: set.notes,
        bodyweightKg: set.bodyweightUsed,
      ),
    );
  }

  /// Moves this session's sets of the exercise to another exercise, for a
  /// set logged under the wrong one (FR-TRN-48).
  Future<void> _moveToAnother() async {
    final l10n = AppLocalizations.of(context);
    final from = widget.exercise.exerciseId;
    final all = await ref.read(exercisesProvider.future);
    if (!mounted) return;
    final picked = await pickExercise(
      context,
      title: l10n.trainMoveSetsTitle(widget.exercise.name ?? ''),
      exercises: [
        for (final e in all)
          if (e.id != from) e,
      ],
    );
    if (picked == null || !mounted) return;
    await _run(
      () => _api.patchWorkoutsByIdExercisesByExerciseEntryId(
        id: widget.workoutId,
        exerciseEntryId: widget.exercise.id!,
        body: UpdateWorkoutExerciseRequest(exerciseId: picked.id),
      ),
      l10n.trainSetsMoved(picked.name ?? ''),
      () => _api.patchWorkoutsByIdExercisesByExerciseEntryId(
        id: widget.workoutId,
        exerciseEntryId: widget.exercise.id!,
        body: UpdateWorkoutExerciseRequest(exerciseId: from),
      ),
    );
  }

  Future<void> _delete() async {
    final l10n = AppLocalizations.of(context);
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.trainDeleteSetTitle),
        content: Text(l10n.trainDeleteSetBody),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: Text(l10n.cancel),
          ),
          TextButton(
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(l10n.trainDeleteSet),
          ),
        ],
      ),
    );
    if (confirmed != true) return;
    if (!mounted) return;
    await _run(
      () => _api.deleteSetsById(
        id: widget.set.id!,
        expectedVersion: widget.set.version,
      ),
      l10n.trainSetDeleted,
      _relog,
    );
  }

  Future<void> _run(
    Future<WorkoutView> Function() change,
    String message,
    Future<void> Function() undo,
  ) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final view = await change();
      unawaited(HapticFeedback.lightImpact());
      if (mounted) Navigator.of(context).pop(SetChanged(view, message, undo));
    } on Object catch (error) {
      if (mounted) {
        setState(() {
          _busy = false;
          _error = error;
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final error = _error;
    return Padding(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s8,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Semantics(
            header: true,
            child: Text(
              l10n.trainSetTitle(widget.set.setNo, widget.exercise.name ?? ''),
              style: TokenText.title,
            ),
          ),
          if (widget.where case final where? when where.isNotEmpty) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(
              where,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ],
          if (widget.set.last case final last?) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(
              l10n.trainSetLastTime(
                figuresOf(l10n, widget.exercise, last.toJson()),
              ),
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ],
          const SizedBox(height: TokenSpace.s16),
          ..._weightAndReps(l10n),
          QuantityControls(
            quantities: _quantities,
            seconds: _seconds,
            meters: _meters,
            count: _count,
            value: _value,
            unit: widget.exercise.unit,
            onSeconds: (v) => setState(() => _seconds = v),
            onMeters: (v) => setState(() => _meters = v),
            onCount: (v) => setState(() => _count = v),
            onValue: (v) => setState(() => _value = v),
          ),
          const SizedBox(height: TokenSpace.s16),
          Segmented<String>(
            semanticLabel: l10n.trainSetKind,
            segments: [
              ('WARMUP', l10n.trainWarmUp),
              ('WORKING', l10n.trainKindWorking),
              ('DROP', l10n.trainDropSet),
            ],
            selected: _kind,
            onSelected: (kind) => setState(() => _kind = kind),
          ),
          const SizedBox(height: TokenSpace.s8),
          _EffortRow(
            rpe: _rpe,
            onChanged: _busy ? null : (rpe) => setState(() => _rpe = rpe),
          ),
          if (widget.canOpenSession)
            _SheetRow(
              icon: LucideIcons.calendarDays,
              label: l10n.trainOpenWholeSession,
              onTap: _busy
                  ? null
                  : () => Navigator.of(context).pop(const OpenSession()),
            ),
          _SheetRow(
            icon: LucideIcons.arrowLeftRight,
            label: l10n.trainWrongExercise,
            onTap: _busy ? null : _moveToAnother,
          ),
          if (error != null) ...[
            const SizedBox(height: TokenSpace.s12),
            ErrorMessage(ApiProblem.from(error).message(l10n)),
          ],
          const SizedBox(height: TokenSpace.s16),
          _buttons(l10n),
        ],
      ),
    );
  }

  /// The weight and reps steppers, and the unit the weight was logged in,
  /// for an exercise that records them.
  List<Widget> _weightAndReps(AppLocalizations l10n) {
    final rule = WeightRule.parse(widget.exercise.weightRule?.value);
    final step = TrainFormat.load(_step);
    return [
      if (_quantities.contains(SetQuantity.weight) ||
          _quantities.contains(SetQuantity.reps))
        Row(
          children: [
            if (_quantities.contains(SetQuantity.weight))
              Expanded(
                child: StepperField(
                  value: TrainFormat.load(_load),
                  unit: rule.unit(l10n, _unit.symbol(l10n)),
                  semanticsLabel: l10n.trainWeight,
                  decreaseLabel: l10n.trainDecreaseWeight(
                    step,
                    _unit.symbol(l10n),
                  ),
                  increaseLabel: l10n.trainIncreaseWeight(
                    step,
                    _unit.symbol(l10n),
                  ),
                  onStep: _stepLoad,
                  onTyped: _setLoad,
                ),
              ),
            if (_quantities.contains(SetQuantity.weight) &&
                _quantities.contains(SetQuantity.reps))
              const SizedBox(width: TokenSpace.s8),
            if (_quantities.contains(SetQuantity.reps))
              Expanded(
                child: StepperField(
                  value: '$_reps',
                  unit: l10n.trainReps,
                  decimal: false,
                  semanticsLabel: l10n.trainReps,
                  decreaseLabel: l10n.trainDecreaseReps,
                  increaseLabel: l10n.trainIncreaseReps,
                  onStep: (direction) => _setReps(_reps + direction),
                  onTyped: (n) => _setReps(n.round()),
                ),
              ),
          ],
        ),
      // Relabels a set typed in the wrong unit: the number stays
      // (FR-TRN-49).
      if (_quantities.contains(SetQuantity.weight)) ...[
        const SizedBox(height: TokenSpace.s8),
        Row(
          children: [
            Text(
              l10n.trainLoggedIn,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
            const SizedBox(width: TokenSpace.s8),
            Expanded(
              child: Segmented<WeightUnit>(
                key: const ValueKey('setUnit'),
                semanticLabel: l10n.trainLoggedIn,
                segments: [
                  (WeightUnit.kg, l10n.trainKg),
                  (WeightUnit.lb, l10n.trainLb),
                ],
                selected: _unit,
                onSelected: (unit) => setState(() => _unit = unit),
              ),
            ),
          ],
        ),
        if (_unit != _typed.unit)
          Padding(
            padding: const EdgeInsets.only(top: TokenSpace.s4),
            child: Text(
              l10n.trainLoggedInHint,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ),
      ],
    ];
  }

  /// Delete, and save.
  Widget _buttons(AppLocalizations l10n) => Row(
    children: [
      SizedBox(
        height: 52,
        child: OutlinedButton(
          onPressed: _busy ? null : _delete,
          child: Text(
            l10n.trainDeleteSet,
            style: const TextStyle(color: TokenColors.statusWarning),
          ),
        ),
      ),
      const SizedBox(width: TokenSpace.s8),
      Expanded(
        child: GradientButton(
          label: l10n.trainSaveSet,
          onPressed: _busy ? null : _save,
        ),
      ),
    ],
  );
}

/// The set's effort (FR-TRN-12): "Effort · @ 8", tapped to change.
class _EffortRow extends ConsumerWidget {
  const _EffortRow({required this.rpe, required this.onChanged});

  final num? rpe;
  final ValueChanged<num?>? onChanged;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final effort = Effort.label(l10n, ref.watch(effortScaleProvider), rpe);
    return _SheetRow(
      key: const ValueKey('setEffort'),
      icon: LucideIcons.gauge,
      label: effort == null
          ? l10n.trainEffort
          : '${l10n.trainEffort} · $effort',
      onTap: onChanged == null
          ? null
          : () async {
              final picked = await pickEffort(context, rpe: rpe);
              if (picked != null) onChanged!(picked.rpe);
            },
    );
  }
}

class _SheetRow extends StatelessWidget {
  const _SheetRow({
    super.key,
    required this.icon,
    required this.label,
    this.onTap,
  });

  final IconData icon;
  final String label;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      onTap: onTap,
      child: ConstrainedBox(
        constraints: const BoxConstraints(
          minHeight: TokenLayout.minTouchTarget + 4,
        ),
        child: Row(
          children: [
            Icon(icon, size: 18, color: TokenColors.textMuted),
            const SizedBox(width: TokenSpace.s12),
            Expanded(child: Text(label, style: TokenText.bodyS)),
            const Icon(
              LucideIcons.chevronRight,
              size: 16,
              color: TokenColors.textMuted,
            ),
          ],
        ),
      ),
    );
  }
}

/// A sheet listing [exercises] with a search, for picking one.
Future<ExerciseItem?> pickExercise(
  BuildContext context, {
  required String title,
  required List<ExerciseItem> exercises,
  Widget Function(ExerciseItem)? subtitle,
  List<ExerciseItem> first = const [],
  String? firstLabel,
  String? hint,
}) => showAppSheet<ExerciseItem>(
  context: context,
  isScrollControlled: true,
  backgroundColor: TokenColors.bgBase,
  builder: (context) => _ExercisePicker(
    title: title,
    hint: hint,
    exercises: exercises,
    subtitle: subtitle,
    first: first,
    firstLabel: firstLabel,
  ),
);

class _ExercisePicker extends StatefulWidget {
  const _ExercisePicker({
    required this.title,
    required this.exercises,
    required this.first,
    this.subtitle,
    this.firstLabel,
    this.hint,
  });

  final String title;
  final String? hint;
  final List<ExerciseItem> exercises;
  final List<ExerciseItem> first;
  final String? firstLabel;
  final Widget Function(ExerciseItem)? subtitle;

  @override
  State<_ExercisePicker> createState() => _ExercisePickerState();
}

class _ExercisePickerState extends State<_ExercisePicker> {
  String _query = '';

  bool _matches(ExerciseItem e) {
    final q = _query.trim().toLowerCase();
    if (q.isEmpty) return true;
    return (e.name ?? '').toLowerCase().contains(q) ||
        (e.aliases).any((a) => a.toLowerCase().contains(q));
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final firstIds = {for (final e in widget.first) e.id};
    final first = widget.first.where(_matches).toList();
    final rest = widget.exercises
        .where((e) => !firstIds.contains(e.id) && _matches(e))
        .toList();
    Widget tile(ExerciseItem e) => ListTile(
      minTileHeight: 56,
      title: Text(e.name ?? ''),
      subtitle: widget.subtitle?.call(e),
      trailing: const Icon(LucideIcons.chevronRight, size: 18),
      onTap: () => Navigator.of(context).pop(e),
    );
    return SizedBox(
      height: MediaQuery.sizeOf(context).height * 0.8,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 16, 16, 8),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(widget.title, style: TokenText.title),
                if (widget.hint case final hint?) ...[
                  const SizedBox(height: TokenSpace.s4),
                  Text(
                    hint,
                    style: TokenText.bodyS.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                ],
                const SizedBox(height: TokenSpace.s12),
                TextField(
                  autofocus: false,
                  decoration: InputDecoration(
                    prefixIcon: const Icon(LucideIcons.search),
                    hintText: l10n.trainSearchExercises,
                  ),
                  onChanged: (text) => setState(() => _query = text),
                ),
              ],
            ),
          ),
          Expanded(
            child: ListView(
              padding: EdgeInsets.zero.clearSystemBar(context),
              children: [
                if (first.isNotEmpty && widget.firstLabel != null)
                  Padding(
                    padding: const EdgeInsets.fromLTRB(16, 8, 16, 4),
                    child: Text(
                      widget.firstLabel!.toUpperCase(),
                      style: TokenText.label.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                  ),
                for (final e in first) tile(e),
                if (first.isNotEmpty && rest.isNotEmpty)
                  const Divider(height: 16),
                for (final e in rest) tile(e),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
