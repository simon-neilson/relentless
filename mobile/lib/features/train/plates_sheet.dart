import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/gradient_button.dart';
import 'live_session.dart';
import 'plate_math.dart';
import 'plate_settings.dart';
import 'train_format.dart';
import 'weight_units.dart';

/// Whether [exercise]'s weight is loaded with plates on a bar, so tapping it
/// opens the plates (FR-TRN-20): a barbell or a Smith machine, its weight the
/// whole bar as shown.
bool loadsPlates(ExerciseView exercise) =>
    (exercise.equipment == ExerciseViewEquipment.barbell ||
        exercise.equipment == ExerciseViewEquipment.smith) &&
    exercise.weightRule == ExerciseViewWeightRule.asShown;

/// The unit [exercise]'s weights are in: `KG` or `LB` (FR-TRN-49). The
/// open set's weight is in it already.
String _unitOf(ExerciseView exercise) => unitOf(exercise).json;

/// Opens the plates for the open set's weight (FR-TRN-20). A Smith machine
/// asks for its bar the first time.
Future<void> showPlatesSheet(
  BuildContext context,
  WidgetRef ref,
  ExerciseView exercise,
) async {
  final unit = _unitOf(exercise);
  var bar = exercise.barLoad;
  if (bar == null && exercise.equipment == ExerciseViewEquipment.smith) {
    bar = await _askBar(context, unit, null);
    if (bar == null || !context.mounted) return;
    final id = exercise.exerciseId;
    if (id != null) ref.read(liveSessionProvider.notifier).setBarLoad(id, bar);
  }
  if (!context.mounted) return;
  await showAppSheet<void>(
    context: context,
    isScrollControlled: true,
    builder: (_) => _PlatesSheet(entryId: exercise.id ?? ''),
  );
}

Future<num?> _askBar(BuildContext context, String unit, num? now) async {
  final l10n = AppLocalizations.of(context);
  final typed = await showDialog<String>(
    context: context,
    builder: (_) => _TextDialog(
      title: l10n.trainPlatesBarTitle,
      text: now == null ? '' : TrainFormat.load(now),
      fieldKey: const ValueKey('trainPlatesBarField'),
      saveKey: const ValueKey('trainPlatesBarSave'),
      number: true,
      suffix: _unitLabel(l10n, unit),
    ),
  );
  final bar = typed == null ? null : num.tryParse(typed.replaceAll(',', '.'));
  return bar == null || bar < 0 || bar > 200 ? null : bar;
}

/// Asks for one line of text, and gives it back when saved.
class _TextDialog extends StatefulWidget {
  const _TextDialog({
    required this.title,
    required this.text,
    required this.fieldKey,
    required this.saveKey,
    this.number = false,
    this.suffix,
    this.helper,
  });

  final String title;
  final String text;
  final Key fieldKey;
  final Key saveKey;
  final bool number;
  final String? suffix;
  final String? helper;

  @override
  State<_TextDialog> createState() => _TextDialogState();
}

class _TextDialogState extends State<_TextDialog> {
  late final _text = TextEditingController(text: widget.text);

  @override
  void dispose() {
    _text.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AlertDialog(
      title: Text(widget.title),
      content: TextField(
        key: widget.fieldKey,
        controller: _text,
        autofocus: true,
        keyboardType: widget.number
            ? const TextInputType.numberWithOptions(decimal: true)
            : TextInputType.text,
        inputFormatters: [
          if (widget.number)
            FilteringTextInputFormatter.allow(RegExp('[0-9.,]')),
        ],
        decoration: InputDecoration(
          suffixText: widget.suffix,
          helperText: widget.helper,
          helperMaxLines: 2,
        ),
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.of(context).pop(),
          child: Text(l10n.cancel),
        ),
        TextButton(
          key: widget.saveKey,
          onPressed: () => Navigator.of(context).pop(_text.text),
          child: Text(l10n.trainNoteSave),
        ),
      ],
    );
  }
}

String _unitLabel(AppLocalizations l10n, String unit) =>
    unit == 'LB' ? l10n.trainImportLb : l10n.trainKg;

class _PlatesSheet extends ConsumerWidget {
  const _PlatesSheet({required this.entryId});

  /// The exercise's entry in the session, read afresh as it changes.
  final String entryId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final state = ref.watch(liveSessionProvider);
    final exercise = state.workout?.exercises
        ?.where((e) => e.id == entryId)
        .firstOrNull;
    final weight = state.draftLoad;
    if (exercise == null || weight == null) return const SizedBox.shrink();
    final controller = ref.read(liveSessionProvider.notifier);
    final settings = ref.watch(plateSettingsProvider);
    final unit = _unitOf(exercise);
    final unitLabel = _unitLabel(l10n, unit);
    final bar = exercise.barLoad ?? (unit == 'LB' ? 45 : 20);
    final plates = settings.plates(unit);
    final math = PlateMath(bar: bar, plates: plates);
    final load = math.load(weight);
    final below = load == null ? math.below(weight) : null;
    final above = load == null ? math.above(weight) : null;
    final warmups = math.warmups(weight, settings.ramp);
    final canWarm = controller.canAddWarmups(exercise, warmups.length);
    String w(num value) => '${TrainFormat.load(value)} $unitLabel';

    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Flexible(
          child: SingleChildScrollView(
            padding: const EdgeInsets.fromLTRB(
              TokenLayout.screenPaddingX,
              TokenSpace.s16,
              TokenLayout.screenPaddingX,
              TokenSpace.s8,
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Text(w(weight), style: TokenText.title),
                const SizedBox(height: TokenSpace.s4),
                Row(
                  children: [
                    InkWell(
                      key: const ValueKey('trainPlatesBar'),
                      borderRadius: BorderRadius.circular(TokenRadius.chip),
                      onTap: () async {
                        final changed = await _askBar(context, unit, bar);
                        final id = exercise.exerciseId;
                        if (changed != null && id != null) {
                          controller.setBarLoad(id, changed);
                        }
                      },
                      child: ConstrainedBox(
                        constraints: const BoxConstraints(
                          minHeight: TokenLayout.minTouchTarget,
                        ),
                        child: Align(
                          widthFactor: 1,
                          child: Text(
                            load == null
                                ? l10n.trainPlatesBar(w(bar))
                                : l10n.trainPlatesBarEachSide(w(bar)),
                            style: TokenText.bodyS.copyWith(
                              color: TokenColors.accentLight,
                            ),
                          ),
                        ),
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: TokenSpace.s8),
                if (load != null) ...[
                  _BarDrawing(perSide: load.perSide, plates: plates),
                  const SizedBox(height: TokenSpace.s12),
                  Wrap(
                    spacing: TokenSpace.s8,
                    runSpacing: TokenSpace.s8,
                    children: [
                      for (final p in _counted(load.perSide))
                        Chip(
                          label: Text(
                            p.count == 1
                                ? TrainFormat.load(p.plate)
                                : '${p.count} × ${TrainFormat.load(p.plate)}',
                          ),
                        ),
                      if (load.perSide.isEmpty)
                        Text(
                          l10n.trainPlatesJustBar,
                          style: TokenText.bodyS.copyWith(
                            color: TokenColors.textMuted,
                          ),
                        ),
                    ],
                  ),
                ] else ...[
                  Text(
                    l10n.trainPlatesCantMake(w(weight)),
                    style: TokenText.body.copyWith(
                      color: TokenColors.statusWarning,
                    ),
                  ),
                  const SizedBox(height: TokenSpace.s8),
                  Wrap(
                    spacing: TokenSpace.s8,
                    children: [
                      for (final near in [below, above])
                        if (near != null)
                          ActionChip(
                            key: ValueKey('trainPlatesUse${near.total}'),
                            label: Text(l10n.trainPlatesUse(w(near.total))),
                            onPressed: () => controller.setLoad(near.total),
                          ),
                    ],
                  ),
                ],
                const SizedBox(height: TokenSpace.s12),
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        l10n.trainPlatesYours(
                          plates.map(TrainFormat.load).join(', '),
                        ),
                        style: TokenText.bodyS.copyWith(
                          color: TokenColors.textMuted,
                        ),
                      ),
                    ),
                    TextButton(
                      key: const ValueKey('trainPlatesChange'),
                      onPressed: () async {
                        final changed = await _askPlates(context, plates);
                        if (changed != null) {
                          await ref
                              .read(plateSettingsProvider.notifier)
                              .setPlates(unit, changed);
                        }
                      },
                      child: Text(l10n.trainPlatesChange),
                    ),
                  ],
                ),
                if (canWarm) ...[
                  const SizedBox(height: TokenSpace.s12),
                  Text(l10n.trainPlatesWarmups, style: TokenText.label),
                  const SizedBox(height: TokenSpace.s4),
                  for (final set in warmups)
                    Padding(
                      padding: const EdgeInsets.symmetric(vertical: 2),
                      child: Text(
                        '${w(set.load)} × ${set.reps}',
                        style: TokenText.body,
                      ),
                    ),
                ],
              ],
            ),
          ),
        ),
        if (canWarm)
          BottomActionBar(
            child: GradientButton(
              key: const ValueKey('trainAddWarmups'),
              label: l10n.trainPlatesAddWarmups(warmups.length),
              onPressed: () {
                final added = controller.addWarmups([
                  for (final set in warmups) (load: set.load, reps: set.reps),
                ]);
                if (added) Navigator.of(context).pop();
              },
            ),
          )
        else
          const BottomActionBar(child: SizedBox.shrink()),
      ],
    );
  }

  static List<({num plate, int count})> _counted(List<num> perSide) {
    final counts = <num, int>{};
    for (final p in perSide) {
      counts[p] = (counts[p] ?? 0) + 1;
    }
    return [for (final e in counts.entries) (plate: e.key, count: e.value)];
  }

  Future<List<num>?> _askPlates(BuildContext context, List<num> now) async {
    final l10n = AppLocalizations.of(context);
    final typed = await showDialog<String>(
      context: context,
      builder: (_) => _TextDialog(
        title: l10n.trainPlatesYoursTitle,
        text: now.map(TrainFormat.load).join(', '),
        fieldKey: const ValueKey('trainPlatesField'),
        saveKey: const ValueKey('trainPlatesSave'),
        helper: l10n.trainPlatesHint,
      ),
    );
    if (typed == null) return null;
    final plates = [
      for (final part in typed.split(RegExp(r'[,\s]+')))
        if (num.tryParse(part) case final p? when p > 0 && p <= 100) p,
    ];
    return plates.isEmpty ? null : plates.toSet().toList();
  }
}

/// The bar with its plates on each side, largest nearest the middle, each
/// as tall as its weight among your plates and coloured by it.
class _BarDrawing extends StatelessWidget {
  const _BarDrawing({required this.perSide, required this.plates});

  final List<num> perSide;
  final List<num> plates;

  static const _colours = [
    TokenColors.accentBlue,
    TokenColors.statusError,
    TokenColors.statusWarning,
    TokenColors.statusGood,
    TokenColors.accentLight,
    TokenColors.entryOut,
    TokenColors.entryIn,
  ];

  Widget _plate(num p) {
    final rank = plates.indexOf(p);
    final largest = plates.isEmpty ? p : plates.first;
    final colour = _colours[(rank < 0 ? 0 : rank) % _colours.length];
    return Container(
      width: 22,
      height: 36 + 52 * (p / largest).clamp(0, 1),
      margin: const EdgeInsets.symmetric(horizontal: 1),
      decoration: BoxDecoration(
        color: colour,
        borderRadius: BorderRadius.circular(4),
      ),
      alignment: Alignment.center,
      child: RotatedBox(
        quarterTurns: 3,
        child: Text(
          TrainFormat.load(p),
          style: TokenText.label.copyWith(color: TokenColors.textOnGradient),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final sleeve = Container(
      width: 28,
      height: 8,
      color: TokenColors.textMuted,
    );
    return ExcludeSemantics(
      child: SizedBox(
        height: 96,
        child: FittedBox(
          fit: BoxFit.scaleDown,
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              sleeve,
              for (final p in perSide.reversed) _plate(p),
              Container(width: 96, height: 8, color: TokenColors.textMuted),
              for (final p in perSide) _plate(p),
              sleeve,
            ],
          ),
        ),
      ),
    );
  }
}
