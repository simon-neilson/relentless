import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/gradient_button.dart';
import '../log/day_data.dart';
import '../stats/stats_format.dart';
import '../today/energy_budget.dart';
import '../today/today_data.dart';
import 'macro_split.dart';
import 'structure/catalog_settings.dart';

const _protein = 'macros.defaultProteinShare';
const _fat = 'macros.defaultFatShare';
const _fibre = 'macros.fibrePerThousandKcal';

/// The default macro split's settings, in the server's list.
const defaultMacroKeys = [_protein, _fat, _fibre];

/// Today's figures, for the grams the shares come to and the goals of the
/// person's own; null while they load.
final macroDayProvider = Provider.autoDispose<DayResponse?>(
  (ref) =>
      ref.watch(dayStatsProvider(apiDate(ref.watch(currentDayProvider)))).value,
);

/// Default macro targets (FR-TRD-17, D78): for a macro with no goal of its
/// own, Today's bar fills against these shares of the day's calorie budget,
/// and carbs get what's left. The sheet shows the split as a bar and, at the
/// day's budget, the grams each part comes to; a macro with a goal of the
/// person's own shows that goal in place of its share.
Future<void> showDefaultMacrosSheet(
  BuildContext context,
  List<SettingValue> settings,
) => showAppSheet<void>(
  context: context,
  isScrollControlled: true,
  builder: (_) => DefaultMacrosSheet(settings: settings),
);

class DefaultMacrosSheet extends ConsumerStatefulWidget {
  const DefaultMacrosSheet({super.key, required this.settings});

  final List<SettingValue> settings;

  @override
  ConsumerState<DefaultMacrosSheet> createState() => _DefaultMacrosSheetState();
}

class _DefaultMacrosSheetState extends ConsumerState<DefaultMacrosSheet> {
  late final _proteinText = TextEditingController(
    text: _percent(_value(_protein)),
  );
  late final _fatText = TextEditingController(text: _percent(_value(_fat)));
  late final _fibreText = TextEditingController(text: _number(_value(_fibre)));
  bool _busy = false;
  String? _problem;

  SettingValue? _setting(String key) =>
      widget.settings.where((s) => s.key == key).firstOrNull;

  num _value(String key) => (_setting(key)?.value as num?) ?? 0;

  static String _percent(num share) => (share * 100).round().toString();

  static String _number(num n) =>
      n == n.roundToDouble() ? n.toInt().toString() : n.toString();

  @override
  void dispose() {
    _proteinText.dispose();
    _fatText.dispose();
    _fibreText.dispose();
    super.dispose();
  }

  /// The three values to save, or null with [_problem] set.
  Map<String, JsonNode>? _read(AppLocalizations l10n) {
    final protein = int.tryParse(_proteinText.text.trim());
    final fat = int.tryParse(_fatText.text.trim());
    final fibre = num.tryParse(_fibreText.text.trim());
    if (protein == null || fat == null || fibre == null) {
      setState(() => _problem = l10n.settingSheetNotANumber);
      return null;
    }
    bool inRange(String key, num value) {
      final s = _setting(key);
      return (s?.min == null || value >= s!.min!) &&
          (s?.max == null || value <= s!.max!);
    }

    if (!inRange(_protein, protein / 100) ||
        !inRange(_fat, fat / 100) ||
        !inRange(_fibre, fibre)) {
      setState(() => _problem = l10n.defaultMacrosOutOfRange);
      return null;
    }
    if (protein + fat > 100) {
      setState(() => _problem = l10n.defaultMacrosTooMuch);
      return null;
    }
    return {
      _protein: JsonNode(protein / 100),
      _fat: JsonNode(fat / 100),
      _fibre: JsonNode(fibre),
    };
  }

  Future<void> _save({bool reset = false}) async {
    final l10n = AppLocalizations.of(context);
    final body = reset
        ? {for (final key in defaultMacroKeys) key: const JsonNode(null)}
        : _read(l10n);
    if (body == null) return;
    setState(() {
      _busy = true;
      _problem = null;
    });
    try {
      await saveSettings(ref, body);
      if (!mounted) return;
      // Today's macro bars follow at once.
      ref.read(entriesChangedProvider.notifier).changed();
      Navigator.of(context).pop();
    } on Object catch (error) {
      if (mounted) {
        setState(() => _problem = ApiProblem.from(error).message(l10n));
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  /// Moves a share or fibre figure by [by], kept inside its setting's range.
  void _step(String key, TextEditingController controller, num by) {
    final now = num.tryParse(controller.text.trim()) ?? 0;
    final setting = _setting(key);
    final scale = key == _fibre ? 1 : 100;
    final low = (setting?.min ?? 0) * scale;
    final high = (setting?.max ?? double.infinity) * scale;
    final next = (now + by).clamp(low, high);
    setState(() {
      controller.text = _number(next);
      _problem = null;
    });
  }

  /// The goals of the person's own on today's macros, in grams.
  Map<String, double> _ownGoals(DayResponse? day) => {
    for (final t in (day?.targets ?? const <TargetView>[]).reversed)
      if (t.byDefault != true && t.metric != null && t.value != null)
        t.metric!: t.value!.toDouble(),
  };

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final day = ref.watch(macroDayProvider);
    final budget = day == null ? null : EnergyBudget.of(day)?.budget;
    final split = MacroSplit.of(
      budget: budget,
      own: _ownGoals(day),
      proteinPct: int.tryParse(_proteinText.text.trim()) ?? 0,
      fatPct: int.tryParse(_fatText.text.trim()) ?? 0,
      fibrePerThousand: double.tryParse(_fibreText.text.trim()) ?? 0,
    );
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
              mainAxisSize: MainAxisSize.min,
              children: [
                Text(l10n.defaultMacrosTitle, style: TokenText.title),
                const SizedBox(height: TokenSpace.s8),
                Text(
                  l10n.defaultMacrosBody,
                  style: TokenText.body.copyWith(color: TokenColors.textMuted),
                ),
                const SizedBox(height: TokenSpace.s16),
                MacroSplitBar(split: split),
                const SizedBox(height: TokenSpace.s8),
                ..._macroRows(l10n, split),
                const SizedBox(height: TokenSpace.s8),
                Text(
                  budget == null
                      ? l10n.defaultMacrosNoBudget
                      : l10n.defaultMacrosGramsAt(StatsFormat.whole(budget)),
                  key: const ValueKey('defaultMacros-gramsAt'),
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
                if (_problem case final problem?) ...[
                  const SizedBox(height: TokenSpace.s12),
                  ErrorMessage(problem),
                ],
              ],
            ),
          ),
        ),
        BottomActionBar(
          child: Row(
            children: [
              Expanded(
                child: OutlinedButton(
                  onPressed: _busy ? null : () => _save(reset: true),
                  child: Text(l10n.defaultMacrosReset),
                ),
              ),
              const SizedBox(width: TokenSpace.s12),
              Expanded(
                child: GradientButton(
                  key: const ValueKey('defaultMacros-save'),
                  label: l10n.settingSheetDone,
                  busy: _busy,
                  onPressed: _save,
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }

  /// One row for each macro, then fibre.
  List<Widget> _macroRows(AppLocalizations l10n, MacroSplit split) => [
    _rowFor(
      l10n,
      split,
      metric: macroMetrics.protein,
      colour: MacroSplitBar.proteinColour,
      name: l10n.defaultMacrosProtein,
      grams: split.proteinG,
      stepper: _Stepper(
        id: 'protein',
        controller: _proteinText,
        suffix: '%',
        onStep: (by) => _step(_protein, _proteinText, by),
        onChanged: () => setState(() {}),
      ),
    ),
    _rowFor(
      l10n,
      split,
      metric: macroMetrics.fat,
      colour: MacroSplitBar.fatColour,
      name: l10n.defaultMacrosFat,
      grams: split.fatG,
      stepper: _Stepper(
        id: 'fat',
        controller: _fatText,
        suffix: '%',
        onStep: (by) => _step(_fat, _fatText, by),
        onChanged: () => setState(() {}),
      ),
    ),
    _rowFor(
      l10n,
      split,
      metric: macroMetrics.carbs,
      colour: MacroSplitBar.carbsColour,
      name: l10n.defaultMacrosCarbsName,
      note: l10n.defaultMacrosCarbsNote,
      grams: split.carbsG,
      stepper: _RestBox(
        key: const ValueKey('defaultMacros-carbs'),
        percent: (split.carbsShare * 100).round(),
      ),
    ),
    _rowFor(
      l10n,
      split,
      metric: macroMetrics.fibre,
      colour: null,
      name: l10n.defaultMacrosFibre,
      note: l10n.defaultMacrosFibreUnit,
      grams: split.fibreG,
      last: true,
      stepper: _Stepper(
        id: 'fibre',
        controller: _fibreText,
        suffix: ' g',
        decimal: true,
        onStep: (by) => _step(_fibre, _fibreText, by),
        onChanged: () => setState(() {}),
      ),
    ),
  ];

  /// A macro's row: its goal where it has one of its own, else [stepper].
  Widget _rowFor(
    AppLocalizations l10n,
    MacroSplit split, {
    required String metric,
    required Color? colour,
    required String name,
    required double? grams,
    required Widget stepper,
    String? note,
    bool last = false,
  }) {
    final own = split.isOwn(metric);
    return _MacroRow(
      colour: colour,
      name: name,
      note: own
          ? l10n.defaultMacrosFromGoal(StatsFormat.whole(grams ?? 0))
          : note,
      control: own ? const _GoalPill() : stepper,
      grams: grams,
      last: last,
    );
  }
}

/// The day's calorie budget split between protein, fat and carbs, as one
/// bar with each part's share above it.
class MacroSplitBar extends StatelessWidget {
  const MacroSplitBar({super.key, required this.split});

  final MacroSplit split;

  static const proteinColour = TokenColors.accentBlue;
  static const fatColour = TokenColors.accentLight;
  static const carbsColour = TokenColors.textMuted;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final parts = [
      (split.proteinShare, proteinColour, l10n.defaultMacrosProtein),
      (split.fatShare, fatColour, l10n.defaultMacrosFat),
      (split.carbsShare, carbsColour, l10n.defaultMacrosCarbsName),
    ].where((p) => p.$1 > 0).toList();
    if (parts.isEmpty) return const SizedBox.shrink();
    int flex(double share) => (share * 1000).round().clamp(1, 1000);
    final label = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return Semantics(
      label: l10n.defaultMacrosSplitSemantics(
        (split.proteinShare * 100).round(),
        (split.fatShare * 100).round(),
        (split.carbsShare * 100).round(),
      ),
      excludeSemantics: true,
      child: Column(
        key: const ValueKey('defaultMacros-split'),
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              for (final (share, _, name) in parts)
                Expanded(
                  flex: flex(share),
                  child: Text(
                    l10n.defaultMacrosSplitPart(name, (share * 100).round()),
                    style: label,
                    maxLines: 1,
                    overflow: TextOverflow.clip,
                    softWrap: false,
                  ),
                ),
            ],
          ),
          const SizedBox(height: TokenSpace.s4),
          ClipRRect(
            borderRadius: BorderRadius.circular(TokenRadius.pill),
            child: SizedBox(
              height: 12,
              child: Row(
                children: [
                  for (final (i, (share, colour, _)) in parts.indexed) ...[
                    if (i > 0) const SizedBox(width: 3),
                    Expanded(
                      flex: flex(share),
                      child: ColoredBox(color: colour),
                    ),
                  ],
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}

/// One macro: its colour, name and a note, the control that sets it, and
/// the grams it comes to at the day's budget.
class _MacroRow extends StatelessWidget {
  const _MacroRow({
    required this.colour,
    required this.name,
    required this.control,
    required this.grams,
    this.note,
    this.last = false,
  });

  final Color? colour;
  final String name;
  final String? note;
  final Widget control;
  final double? grams;
  final bool last;

  @override
  Widget build(BuildContext context) {
    final colour = this.colour;
    final note = this.note;
    final grams = this.grams;
    return Container(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s10),
      decoration: BoxDecoration(
        border: last
            ? null
            : const Border(bottom: BorderSide(color: TokenColors.borderFaint)),
      ),
      child: Row(
        children: [
          if (colour != null) ...[
            Container(
              width: 10,
              height: 10,
              decoration: BoxDecoration(
                color: colour,
                borderRadius: BorderRadius.circular(3),
              ),
            ),
            const SizedBox(width: TokenSpace.s10),
          ],
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(name, style: TokenText.body),
                if (note != null)
                  Text(
                    note,
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
              ],
            ),
          ),
          const SizedBox(width: TokenSpace.s8),
          SizedBox(width: 128, child: control),
          SizedBox(
            width: 60,
            child: grams == null
                ? null
                : Text.rich(
                    TextSpan(
                      text: StatsFormat.whole(grams),
                      style: TokenText.title,
                      children: [
                        TextSpan(
                          text: ' g',
                          style: TokenText.caption.copyWith(
                            color: TokenColors.textMuted,
                          ),
                        ),
                      ],
                    ),
                    textAlign: TextAlign.right,
                  ),
          ),
        ],
      ),
    );
  }
}

/// − and + either side of a figure that can also be typed.
class _Stepper extends StatelessWidget {
  const _Stepper({
    required this.id,
    required this.controller,
    required this.suffix,
    required this.onStep,
    required this.onChanged,
    this.decimal = false,
  });

  final String id;
  final TextEditingController controller;
  final String suffix;
  final void Function(num by) onStep;
  final VoidCallback onChanged;
  final bool decimal;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Container(
      height: TokenLayout.minTouchTarget,
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.chip),
        border: Border.all(color: TokenColors.borderGlass),
      ),
      child: Row(
        children: [
          _StepButton(
            key: ValueKey('defaultMacros-$id-less'),
            icon: LucideIcons.minus,
            tooltip: l10n.defaultMacrosLess,
            onPressed: () => onStep(-1),
          ),
          Expanded(
            child: TextField(
              key: ValueKey('defaultMacros-$id'),
              controller: controller,
              textAlign: TextAlign.center,
              style: TokenText.title,
              keyboardType: TextInputType.numberWithOptions(decimal: decimal),
              inputFormatters: [
                FilteringTextInputFormatter.allow(
                  RegExp(decimal ? r'[0-9.]' : r'[0-9]'),
                ),
              ],
              onChanged: (_) => onChanged(),
              decoration: InputDecoration(
                isDense: true,
                border: InputBorder.none,
                enabledBorder: InputBorder.none,
                focusedBorder: InputBorder.none,
                filled: false,
                contentPadding: EdgeInsets.zero,
                suffixText: suffix,
                suffixStyle: TokenText.caption.copyWith(
                  color: TokenColors.textMuted,
                ),
              ),
            ),
          ),
          _StepButton(
            key: ValueKey('defaultMacros-$id-more'),
            icon: LucideIcons.plus,
            tooltip: l10n.defaultMacrosMore,
            onPressed: () => onStep(1),
          ),
        ],
      ),
    );
  }
}

class _StepButton extends StatelessWidget {
  const _StepButton({
    super.key,
    required this.icon,
    required this.tooltip,
    required this.onPressed,
  });

  final IconData icon;
  final String tooltip;
  final VoidCallback onPressed;

  @override
  Widget build(BuildContext context) => IconButton(
    icon: Icon(icon, size: 18, color: TokenColors.accentLight),
    tooltip: tooltip,
    visualDensity: VisualDensity.compact,
    constraints: const BoxConstraints(minWidth: 36, minHeight: 36),
    onPressed: onPressed,
  );
}

/// Carbs' share: what's left once the others are taken, set by them.
class _RestBox extends StatelessWidget {
  const _RestBox({super.key, required this.percent});

  final int percent;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Container(
      height: TokenLayout.minTouchTarget,
      alignment: Alignment.center,
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(TokenRadius.chip),
        border: Border.all(color: TokenColors.borderFaint),
      ),
      child: Text.rich(
        TextSpan(
          text: '${l10n.defaultMacrosRest}  ',
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          children: [TextSpan(text: '$percent%', style: TokenText.title)],
        ),
      ),
    );
  }
}

/// In place of a share, where the macro has a goal of the person's own.
class _GoalPill extends StatelessWidget {
  const _GoalPill();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Container(
      height: TokenLayout.minTouchTarget,
      alignment: Alignment.center,
      decoration: BoxDecoration(
        color: TokenColors.textTarget.withValues(alpha: 0.12),
        borderRadius: BorderRadius.circular(TokenRadius.chip),
        border: Border.all(
          color: TokenColors.textTarget.withValues(alpha: 0.45),
        ),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          const Icon(
            LucideIcons.target,
            size: 16,
            color: TokenColors.textTarget,
          ),
          const SizedBox(width: TokenSpace.s4),
          Text(
            l10n.defaultMacrosYourGoal,
            style: TokenText.bodyS.copyWith(color: TokenColors.textTarget),
          ),
        ],
      ),
    );
  }
}
