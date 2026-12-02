import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/gradient_button.dart';
import '../../ui/gradient_text.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../../ui/session_icons.dart';
import 'exercise_library_screen.dart';
import 'library_providers.dart';
import 'session_kinds_providers.dart';
import 'session_type_picker.dart';
import 'stepper_field.dart';
import 'train_format.dart';
import 'weight_rules.dart';

final _exerciseProvider = FutureProvider.autoDispose
    .family<ExerciseItem, String>(
      (ref, id) => ref.watch(apiProvider).training.getExercisesById(id: id),
      retry: (_, _) => null,
    );

/// Adding or editing an exercise (FR-TRN-01, FR-TRN-22): equipment, muscles,
/// how the weight is counted with a live preview, the step, rest and notes.
class ExerciseEditScreen extends ConsumerWidget {
  const ExerciseEditScreen({
    super.key,
    this.exerciseId,
    this.initialName,
    this.copyOfId,
  });

  /// Null for a new exercise.
  final String? exerciseId;

  /// For a new exercise, the exercise it starts as a copy of: its equipment,
  /// weight rule, step, rest, notes and muscles are filled in, ready to change.
  final String? copyOfId;

  /// The name a new exercise starts with, e.g. what a picker search found
  /// nothing for. Saving pops with the saved exercise, as an [ExerciseItem].
  final String? initialName;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final muscles = ref.watch(musclesProvider);
    final existing = exerciseId == null
        ? null
        : ref.watch(_exerciseProvider(exerciseId!));
    final template = exerciseId != null || copyOfId == null
        ? null
        : ref.watch(_exerciseProvider(copyOfId!));
    final ready =
        muscles.hasValue &&
        (existing == null || existing.hasValue) &&
        (template == null || template.hasValue);
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        body: SafeArea(
          child: ready
              ? _Form(
                  exercise: existing?.value,
                  template: template?.value,
                  groups: muscles.value!,
                  initialName: initialName,
                )
              : muscles.hasError ||
                    (existing?.hasError ?? false) ||
                    (template?.hasError ?? false)
              ? Center(
                  child: Text(
                    ApiProblem.from(
                      muscles.error ?? existing?.error ?? template!.error!,
                    ).message(l10n),
                  ),
                )
              : const Center(child: CircularProgressIndicator()),
        ),
      ),
    );
  }
}

class _Form extends ConsumerStatefulWidget {
  const _Form({
    required this.exercise,
    required this.groups,
    this.initialName,
    this.template,
  });

  final ExerciseItem? exercise;

  /// What a new exercise starts as a copy of, if anything.
  final ExerciseItem? template;
  final String? initialName;
  final List<MuscleGroupItem> groups;

  @override
  ConsumerState<_Form> createState() => _FormState();
}

class _FormState extends ConsumerState<_Form> {
  /// Where the fields start from: the exercise being edited, or the one a new
  /// exercise copies. Aliases aren't copied, since names are unique.
  late final ExerciseItem? _source = widget.exercise ?? widget.template;
  late final _name = TextEditingController(
    text: _source?.name ?? widget.initialName ?? '',
  );
  late final _notes = TextEditingController(text: _source?.notes ?? '');
  late String _equipment = _source?.equipment?.value ?? 'MACHINE';
  late WeightRule _rule = WeightRule.parse(_source?.weightRule?.value);
  late num _base = _source?.baseLoad ?? 0;
  late num _step = _source?.weightStep ?? 2.5;
  late int? _rest = _source?.defaultRestSeconds;
  late final Map<String, String> _muscles = {
    for (final m in _source?.muscles ?? const <ExerciseMuscleItem>[])
      m.muscleId!: m.role!.value,
  };
  num _sample = 60;

  /// A new exercise's session type (FR-TRN-39); its sets start out
  /// recording what the type says. Null for what Train always was.
  late String? _typeId = _source?.sessionTypeId;

  /// For a new exercise, the rule and step follow the equipment until you
  /// choose them yourself.
  /// A copy keeps the rule and step it started with.
  late bool _ruleChosen = widget.template != null;
  late bool _stepChosen = widget.template != null;
  bool _saving = false;

  @override
  void dispose() {
    _name.dispose();
    _notes.dispose();
    super.dispose();
  }

  /// Which of your session types a new exercise belongs to.
  Widget _typeRow(AppLocalizations l10n) {
    final kind = kindOf(
      ref.watch(sessionCategoriesProvider).value ?? const [],
      _typeId,
    );
    return ListTile(
      contentPadding: EdgeInsets.zero,
      leading: Icon(sessionIcon(kind?.type.icon ?? kind?.category.icon)),
      title: Text(l10n.kindsSessionType),
      subtitle: kind == null ? null : Text(kind.type.name ?? ''),
      trailing: const Icon(LucideIcons.chevronRight, size: 18),
      onTap: () async {
        final picked = await pickSessionType(context, selected: _typeId);
        if (picked != null && mounted) setState(() => _typeId = picked);
      },
    );
  }

  Future<void> _save() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final router = GoRouter.of(context);
    if (_name.text.trim().isEmpty) {
      messenger.showSnackBar(SnackBar(content: Text(l10n.trainNameNeeded)));
      return;
    }
    final existing = widget.exercise;
    bool? recount;
    if (existing != null &&
        WeightRule.parse(existing.weightRule?.value) != _rule) {
      recount = await showDialog<bool>(
        context: context,
        builder: (context) => AlertDialog(
          title: Text(l10n.trainRecountTitle),
          content: Text(l10n.trainRecountBody),
          actions: [
            TextButton(
              onPressed: () => Navigator.of(context).pop(false),
              child: Text(l10n.trainRecountNo),
            ),
            TextButton(
              onPressed: () => Navigator.of(context).pop(true),
              child: Text(l10n.trainRecountYes),
            ),
          ],
        ),
      );
      if (recount == null) return;
    }
    final body = <String, Object?>{
      'name': _name.text.trim(),
      'equipment': _equipment,
      'weightRule': _rule.value,
      if (_rule == WeightRule.basePlus) 'baseLoad': _base,
      'weightStep': _step,
      'defaultRestSeconds': ?_rest,
      'notes': _notes.text.trim(),
      'muscles': [
        for (final e in _muscles.entries) {'muscleId': e.key, 'role': e.value},
      ],
      if (existing == null) 'sessionTypeId': ?_typeId,
      if (existing != null) 'reviewed': true,
      'recalculatePastSets': ?recount,
    };
    setState(() => _saving = true);
    try {
      final dio = ref.read(dioProvider);
      ExerciseItem? saved;
      if (existing == null) {
        final response = await dio.post<Object?>(
          '/api/v1/exercises',
          data: body,
          options: securedOptions,
        );
        if (response.data case final Map<Object?, Object?> json) {
          saved = ExerciseItem.fromJson(json.cast());
        }
      } else {
        final response = await dio.patch<Object?>(
          '/api/v1/exercises/${existing.id}',
          data: body,
          options: securedOptions,
        );
        if (response.data case final Map<Object?, Object?> json) {
          saved = ExerciseItem.fromJson(json.cast());
        }
      }
      ref.invalidate(exercisesProvider);
      router.pop(saved);
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  /// What a new exercise with this equipment is most likely counted as.
  void _followEquipment(String equipment) {
    if (widget.exercise != null) return;
    if (!_ruleChosen) {
      _rule = switch (equipment) {
        'DUMBBELL' => WeightRule.dumbbellPair,
        'BODYWEIGHT' => WeightRule.bodyweightPlus,
        _ => WeightRule.asShown,
      };
    }
    if (!_stepChosen) {
      _step = equipment == 'MACHINE' ? 5 : 2.5;
    }
  }

  Future<void> _remove() async {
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
      await ref
          .read(dioProvider)
          .delete<Object?>('/api/v1/exercises/${widget.exercise!.id}');
      ref.invalidate(exercisesProvider);
      router.pop();
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  /// Merges this exercise into another: its history moves there and its name
  /// becomes an alias (FR-TRN-02).
  Future<void> _merge() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final router = GoRouter.of(context);
    final self = widget.exercise!;
    final others = (await ref.read(exercisesProvider.future))
        .where((e) => e.id != self.id)
        .toList();
    if (!mounted) return;
    final into = await showAppSheet<ExerciseItem>(
      context: context,
      isScrollControlled: true,
      backgroundColor: TokenColors.bgBase,
      builder: (context) => SafeArea(
        child: SizedBox(
          height: MediaQuery.sizeOf(context).height * 0.7,
          child: Column(
            children: [
              Padding(
                padding: const EdgeInsets.all(16),
                child: Text(
                  l10n.trainMergeInto(self.name ?? ''),
                  style: TokenText.title,
                ),
              ),
              Expanded(
                child: ListView(
                  children: [
                    for (final e in others)
                      ListTile(
                        minTileHeight: 52,
                        title: Text(e.name ?? ''),
                        onTap: () => Navigator.of(context).pop(e),
                      ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
    if (into == null || !mounted) return;
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.trainMergeTitle),
        content: Text(l10n.trainMergeBody(self.name ?? '', into.name ?? '')),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: Text(l10n.cancel),
          ),
          TextButton(
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(l10n.trainMerge),
          ),
        ],
      ),
    );
    if (ok != true) return;
    try {
      await ref
          .read(dioProvider)
          .post<Object?>(
            '/api/v1/exercises/${self.id}/merge',
            data: {'intoId': into.id},
          );
      ref.invalidate(exercisesProvider);
      router.pop();
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(
      fontSize: 12,
      color: TokenColors.textMuted,
    );
    final counted = _rule.counted(_sample, bodyweight: 100, base: _base);
    return Column(
      children: [
        Expanded(
          child: ListView(
            padding: const EdgeInsets.fromLTRB(16, 16, 16, 16),
            children: [
              Row(
                children: [
                  IconButton(
                    icon: const Icon(LucideIcons.x),
                    tooltip: MaterialLocalizations.of(context)
                        .closeButtonTooltip,
                    onPressed: context.pop,
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Text(
                      widget.exercise == null
                          ? l10n.trainNewExercise
                          : l10n.trainEditExercise,
                      style: TokenText.displayL.copyWith(fontSize: 22),
                    ),
                  ),
                  if (widget.exercise != null)
                    IconButton(
                      icon: const Icon(LucideIcons.merge),
                      tooltip: l10n.trainMerge,
                      onPressed: _merge,
                    ),
                  if (widget.exercise != null)
                    IconButton(
                      icon: const Icon(LucideIcons.trash2),
                      tooltip: l10n.trainRemove,
                      onPressed: _remove,
                    ),
                ],
              ),
              if (widget.template case final from?) ...[
                const SizedBox(height: 4),
                Text(
                  l10n.trainExerciseCopyOf(from.name ?? ''),
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              ],
              const SizedBox(height: 12),
              TextField(
                controller: _name,
                decoration: InputDecoration(labelText: l10n.trainExerciseName),
              ),
              if (widget.exercise == null) _typeRow(l10n),
              const SizedBox(height: 12),
              DropdownButtonFormField<String>(
                initialValue: _equipment,
                decoration: InputDecoration(labelText: l10n.trainEquipment),
                items: [
                  for (final (value, _) in equipmentKinds)
                    DropdownMenuItem(
                      value: value,
                      child: Text(equipmentLabel(l10n, value)),
                    ),
                ],
                onChanged: (v) => setState(() {
                  _equipment = v ?? _equipment;
                  _followEquipment(_equipment);
                }),
              ),
              const SizedBox(height: 16),
              SectionLabel(l10n.trainHowCounted),
              const SizedBox(height: 6),
              RadioGroup<WeightRule>(
                groupValue: _rule,
                onChanged: (r) => setState(() {
                  _rule = r ?? _rule;
                  _ruleChosen = true;
                }),
                child: Column(
                  children: [
                    for (final rule in WeightRule.values)
                      RadioListTile<WeightRule>(
                        value: rule,
                        title: Text(
                          rule.title(l10n),
                          style: TokenText.bodyS.copyWith(
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                        subtitle: Text(rule.explain(l10n), style: muted),
                        contentPadding: EdgeInsets.zero,
                      ),
                  ],
                ),
              ),
              if (_rule == WeightRule.basePlus) ...[
                const SizedBox(height: 8),
                Text(l10n.trainBaseLoad, style: muted),
                const SizedBox(height: 4),
                StepperField(
                  value: TrainFormat.load(_base),
                  unit: l10n.trainKg,
                  semanticsLabel: l10n.trainBaseLoad,
                  decreaseLabel: l10n.trainDecreaseWeight(
                    TrainFormat.load(_step),
                  ),
                  increaseLabel: l10n.trainIncreaseWeight(
                    TrainFormat.load(_step),
                  ),
                  onStep: (d) => setState(
                    () => _base = (_base + d * _step).clamp(0, 9999),
                  ),
                  onTyped: (n) => setState(() => _base = n),
                ),
              ],
              const SizedBox(height: 12),
              Row(
                children: [
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(l10n.trainWeightStep, style: muted),
                        const SizedBox(height: 4),
                        StepperField(
                          value: TrainFormat.load(_step),
                          unit: l10n.trainKg,
                          semanticsLabel: l10n.trainWeightStep,
                          decreaseLabel: l10n.trainSmallerStep,
                          increaseLabel: l10n.trainBiggerStep,
                          onStep: (d) => setState(() {
                            _stepChosen = true;
                            _step = ((_step + d * 0.5) * 10).round() / 10 < 0.5
                                ? 0.5
                                : ((_step + d * 0.5) * 10).round() / 10;
                          }),
                          onTyped: (n) => setState(() {
                            _stepChosen = true;
                            _step = n <= 0 ? _step : n;
                          }),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(l10n.trainDefaultRest, style: muted),
                        const SizedBox(height: 4),
                        StepperField(
                          value: _rest == null ? '–' : '${_rest}s',
                          unit: l10n.trainSeconds15,
                          decimal: false,
                          semanticsLabel: l10n.trainDefaultRest,
                          decreaseLabel: l10n.trainLessRest,
                          increaseLabel: l10n.trainMoreRest,
                          onStep: (d) => setState(
                            () =>
                                _rest = ((_rest ?? 90) + d * 15).clamp(0, 900),
                          ),
                          onTyped: (n) =>
                              setState(() => _rest = n.round().clamp(0, 900)),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 16),
              Container(
                padding: const EdgeInsets.all(14),
                decoration: BoxDecoration(
                  color: TokenColors.surfaceGlass,
                  borderRadius: BorderRadius.circular(20),
                  border: Border.all(color: TokenColors.borderGlass),
                  boxShadow: const [TokenGlow.card],
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    SectionLabel(l10n.trainHowSetLooks),
                    const SizedBox(height: 8),
                    Row(
                      children: [
                        SizedBox(
                          width: 170,
                          child: StepperField(
                            value: TrainFormat.load(_sample),
                            unit: _rule.unit(l10n),
                            semanticsLabel: l10n.trainWeight,
                            decreaseLabel: l10n.trainDecreaseWeight(
                              TrainFormat.load(_step),
                            ),
                            increaseLabel: l10n.trainIncreaseWeight(
                              TrainFormat.load(_step),
                            ),
                            onStep: (d) => setState(
                              () => _sample = (_sample + d * _step).clamp(
                                0,
                                9999,
                              ),
                            ),
                            onTyped: (n) => setState(() => _sample = n),
                          ),
                        ),
                        const SizedBox(width: 12),
                        Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(l10n.trainCountsLabel, style: muted),
                            GradientText(
                              '${TrainFormat.load(counted)} ${l10n.trainKg}',
                              style: TokenText.displayM.copyWith(
                                fontSize: 22,
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                          ],
                        ),
                      ],
                    ),
                    if (_rule.needsBodyweight) ...[
                      const SizedBox(height: 6),
                      Text(l10n.trainBodyweightExample, style: muted),
                    ],
                  ],
                ),
              ),
              const SizedBox(height: 16),
              SectionLabel(l10n.trainMuscles),
              Text(l10n.trainMusclesHint, style: muted),
              const SizedBox(height: 6),
              for (final g in widget.groups) ...[
                Padding(
                  padding: const EdgeInsets.only(top: 8, bottom: 4),
                  child: Text(
                    g.name ?? '',
                    style: TokenText.bodyS.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
                Wrap(
                  spacing: 6,
                  runSpacing: 6,
                  children: [
                    for (final m in g.muscles ?? const <MuscleItem>[])
                      _MuscleChip(
                        label: m.name ?? '',
                        role: _muscles[m.id],
                        onTap: () => setState(() {
                          switch (_muscles[m.id]) {
                            case null:
                              _muscles[m.id!] = 'PRIMARY';
                            case 'PRIMARY':
                              _muscles[m.id!] = 'SECONDARY';
                            default:
                              _muscles.remove(m.id);
                          }
                        }),
                      ),
                  ],
                ),
              ],
              const SizedBox(height: 16),
              TextField(
                controller: _notes,
                maxLines: 3,
                decoration: InputDecoration(labelText: l10n.trainNotes),
              ),
            ],
          ),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 0, 16, 20),
          child: GradientButton(
            label: l10n.trainSaveExercise,
            busy: _saving,
            onPressed: _save,
          ),
        ),
      ],
    );
  }
}

/// A muscle to tap through: not worked, primary, secondary.
class _MuscleChip extends StatelessWidget {
  const _MuscleChip({
    required this.label,
    required this.role,
    required this.onTap,
  });

  final String label;
  final String? role;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final text = switch (role) {
      'PRIMARY' => '$label · ${l10n.trainPrimary}',
      'SECONDARY' => '$label · ${l10n.trainSecondary}',
      _ => label,
    };
    // Main: a solid blue chip. Also: a tinted chip with a light blue edge.
    // Both use light text, so each reads clearly on the dark background and
    // the two roles look different at a glance.
    final primary = role == 'PRIMARY';
    final ink = switch (role) {
      'PRIMARY' => TokenColors.textPrimary,
      'SECONDARY' => TokenColors.accentLight,
      _ => null,
    };
    return ChoiceChip(
      label: Text(text),
      selected: role != null,
      onSelected: (_) => onTap(),
      selectedColor: primary
          ? TokenColors.accentBlue
          : TokenColors.userBubbleFill,
      checkmarkColor: ink,
      labelStyle: ink == null ? null : TextStyle(color: ink),
      side: role == 'SECONDARY'
          ? const BorderSide(color: TokenColors.accentLight)
          : null,
    );
  }
}
