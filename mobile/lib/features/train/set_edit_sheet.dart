import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/gradient_button.dart';
import 'quantity_controls.dart';
import 'set_quantities.dart';
import 'stepper_field.dart';
import 'train_format.dart';
import 'weight_rules.dart';

/// What came of editing a finished session's set: the session as it is now.
/// Null when nothing changed.
Future<WorkoutView?> editSet(
  BuildContext context, {
  required ExerciseView exercise,
  required SetView set,
}) => showAppSheet<WorkoutView>(
  context: context,
  isScrollControlled: true,
  useSafeArea: true,
  builder: (_) => SetEditSheet(exercise: exercise, set: set),
);

/// Fixes a set of a finished session (FR-TRN-25): its weight and reps, with
/// the live session's steppers, or deletes it. The server works out the
/// session's volume, records and calories again.
class SetEditSheet extends ConsumerStatefulWidget {
  const SetEditSheet({super.key, required this.exercise, required this.set});

  final ExerciseView exercise;
  final SetView set;

  @override
  ConsumerState<SetEditSheet> createState() => _SetEditSheetState();
}

class _SetEditSheetState extends ConsumerState<SetEditSheet> {
  late num _load = widget.set.loadEntered ?? 0;
  late int _reps = widget.set.reps ?? 0;
  late int? _seconds = widget.set.durationSeconds;
  late num? _meters = widget.set.distanceMeters;
  late int? _count = widget.set.count;
  late num? _value = widget.set.value;
  late final _quantities = quantitiesOf(widget.exercise);
  bool _busy = false;
  Object? _error;

  num get _step => widget.exercise.weightStep ?? 2.5;

  void _stepLoad(int direction) => _setLoad(_load + direction * _step);

  void _setLoad(num load) =>
      setState(() => _load = (load < 0 ? 0 : (load * 100).round() / 100));

  void _setReps(int reps) => setState(() => _reps = reps < 0 ? 0 : reps);

  Future<void> _save() async {
    final set = widget.set;
    final q = _quantities;
    final weight = q.contains(SetQuantity.weight);
    final reps = q.contains(SetQuantity.reps);
    if ((!weight || _load == set.loadEntered) &&
        (!reps || _reps == set.reps) &&
        _seconds == set.durationSeconds &&
        _meters == set.distanceMeters &&
        _count == set.count &&
        _value == set.value) {
      Navigator.of(context).pop();
      return;
    }
    await _run(
      () => ref
          .read(apiProvider)
          .training
          .patchSetsById(
            id: widget.set.id!,
            // Only what the exercise records (FR-TRN-40).
            body: UpdateSetRequest(
              loadEntered: weight ? _load : null,
              reps: reps ? _reps : null,
              durationSeconds: q.contains(SetQuantity.time) ? _seconds : null,
              distanceMeters: q.contains(SetQuantity.distance) ? _meters : null,
              count: q.contains(SetQuantity.count) ? _count : null,
              value: q.contains(SetQuantity.number) ? _value : null,
            ),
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
    await _run(
      () => ref.read(apiProvider).training.deleteSetsById(id: widget.set.id!),
    );
  }

  Future<void> _run(Future<WorkoutView> Function() change) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final view = await change();
      unawaited(HapticFeedback.lightImpact());
      if (mounted) Navigator.of(context).pop(view);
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
    final rule = WeightRule.parse(widget.exercise.weightRule?.value);
    final step = TrainFormat.load(_step);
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
              l10n.trainSetTitle(
                widget.set.setNo ?? 0,
                widget.exercise.name ?? '',
              ),
              style: TokenText.title,
            ),
          ),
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
          if (_quantities.contains(SetQuantity.weight) ||
              _quantities.contains(SetQuantity.reps))
            Row(
              children: [
                if (_quantities.contains(SetQuantity.weight))
                  Expanded(
                    child: StepperField(
                      value: TrainFormat.load(_load),
                      unit: rule.unit(l10n),
                      semanticsLabel: l10n.trainWeight,
                      decreaseLabel: l10n.trainDecreaseWeight(step),
                      increaseLabel: l10n.trainIncreaseWeight(step),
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
          if (error != null) ...[
            const SizedBox(height: TokenSpace.s12),
            ErrorMessage(ApiProblem.from(error).message(l10n)),
          ],
          const SizedBox(height: TokenSpace.s16),
          Row(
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
          ),
        ],
      ),
    );
  }
}
