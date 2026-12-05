import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../api/api_problem.dart';
import '../../../api/api_providers.dart';
import '../../../api/generated/relentless_api.dart';
import '../../../l10n/app_localizations.dart';
import '../../../theme/tokens.g.dart';
import '../../../ui/bottom_insets.dart';
import '../../../ui/error_message.dart';
import '../../../ui/glass_card.dart';
import '../../../ui/gradient_button.dart';
import 'catalog_settings.dart';

/// A setting's value in words, as a row or the sheet shows it.
String settingValueText(
  AppLocalizations l10n,
  SettingValue setting,
  Object? value,
) {
  if (value == null) return l10n.settingNotSet;
  return switch (setting.type) {
    SettingValueType.boolean =>
      value == true ? l10n.settingOn : l10n.settingOff,
    SettingValueType.choice => choiceText(value.toString()),
    SettingValueType.numbers => [
      for (final n in value as List) _number(n),
    ].join(', '),
    SettingValueType.steps => stepsText(value as List),
    _ => _number(value),
  };
}

String _number(Object? n) {
  if (n is num && n == n.roundToDouble()) return n.toInt().toString();
  return n.toString();
}

/// A choice's stored word as a phrase: `doubleProgression` reads "Double
/// progression".
String choiceText(String choice) {
  final words = choice
      .replaceAllMapped(RegExp('([a-z0-9])([A-Z])'), (m) => '${m[1]} ${m[2]}')
      .toLowerCase();
  return words.isEmpty ? words : words[0].toUpperCase() + words.substring(1);
}

/// Steps of a share of weight and reps, as "0% × 10, 50% × 5".
String stepsText(List<Object?> steps) => [
  for (final step in steps)
    if (step is Map) '${_number(step['percent'])}% × ${_number(step['reps'])}',
].join(', ');

/// Reads "50% × 5, 70% × 3" (or "50%x5") back into steps, or null when it
/// doesn't read as steps.
List<Map<String, num>>? parseSteps(String text) {
  final parts = text
      .split(',')
      .map((p) => p.trim())
      .where((p) => p.isNotEmpty)
      .toList();
  final steps = <Map<String, num>>[];
  final pattern = RegExp(r'^(\d+(?:\.\d+)?)\s*%?\s*[x×*]\s*(\d+)$');
  for (final part in parts) {
    final match = pattern.firstMatch(part);
    if (match == null) return null;
    steps.add({'percent': num.parse(match[1]!), 'reps': int.parse(match[2]!)});
  }
  return steps;
}

/// Reads "45, 35, 25" back into numbers, or null when one isn't a number.
List<num>? parseNumbers(String text) {
  final numbers = <num>[];
  for (final part in text.split(',')) {
    final trimmed = part.trim();
    if (trimmed.isEmpty) continue;
    final n = num.tryParse(trimmed);
    if (n == null) return null;
    numbers.add(n);
  }
  return numbers;
}

/// Opens a sheet built from a setting's definition (FR-SET-09): its name,
/// what it does, a control by its kind, its range and default, and Back to
/// the default. A new setting needs nothing more to be changed here.
Future<void> showSettingSheet(BuildContext context, SettingValue setting) =>
    showAppSheet<void>(
      context: context,
      isScrollControlled: true,
      builder: (_) => SettingSheet(setting: setting),
    );

class SettingSheet extends ConsumerStatefulWidget {
  const SettingSheet({super.key, required this.setting});

  final SettingValue setting;

  @override
  ConsumerState<SettingSheet> createState() => _SettingSheetState();
}

class _SettingSheetState extends ConsumerState<SettingSheet> {
  late Object? _value = widget.setting.value;
  late final _text = TextEditingController(text: _initialText());
  bool _busy = false;
  String? _problem;

  SettingValue get _setting => widget.setting;

  String _initialText() {
    final value = _setting.value;
    if (value == null) return '';
    return switch (_setting.type) {
      SettingValueType.numbers => [
        for (final n in value as List) _number(n),
      ].join(', '),
      SettingValueType.steps => stepsText(value as List),
      SettingValueType.integer || SettingValueType.decimal => _number(value),
      _ => '',
    };
  }

  @override
  void dispose() {
    _text.dispose();
    super.dispose();
  }

  bool get _typed => switch (_setting.type) {
    SettingValueType.integer ||
    SettingValueType.decimal ||
    SettingValueType.numbers ||
    SettingValueType.steps => true,
    _ => false,
  };

  /// The typed value, or null with [_problem] set when it can't be read.
  Object? _read(AppLocalizations l10n) {
    final text = _text.text.trim();
    switch (_setting.type) {
      case SettingValueType.integer:
      case SettingValueType.decimal:
        if (text.isEmpty && (_setting.nullable ?? false)) return null;
        final n = _setting.type == SettingValueType.integer
            ? int.tryParse(text)
            : num.tryParse(text);
        if (n == null) throw FormatException(l10n.settingSheetNotANumber);
        return n;
      case SettingValueType.numbers:
        return parseNumbers(text) ??
            (throw FormatException(l10n.settingSheetNotNumbers));
      case SettingValueType.steps:
        return parseSteps(text) ??
            (throw FormatException(l10n.settingSheetNotSteps));
      default:
        return _value;
    }
  }

  Future<void> _save({bool reset = false}) async {
    final l10n = AppLocalizations.of(context);
    Object? value;
    try {
      value = reset ? null : _read(l10n);
    } on FormatException catch (error) {
      setState(() => _problem = error.message);
      return;
    }
    setState(() {
      _busy = true;
      _problem = null;
    });
    try {
      await ref
          .read(apiProvider)
          .settings
          .patchSettings(body: {_setting.key!: JsonNode(value)});
      if (!mounted) return;
      refreshSettingCopies(ref);
      Navigator.of(context).pop();
    } on Object catch (error) {
      if (mounted) {
        setState(() => _problem = ApiProblem.from(error).message(l10n));
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final s = _setting;
    return SingleChildScrollView(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s16,
        TokenLayout.screenPaddingX,
        TokenSpace.s16,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          Text(s.title ?? s.key ?? '', style: TokenText.title),
          if (plainDescription(s.description) case final d?
              when d.isNotEmpty) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              d,
              style: TokenText.body.copyWith(color: TokenColors.textMuted),
            ),
          ],
          const SizedBox(height: TokenSpace.s16),
          _control(l10n),
          const SizedBox(height: TokenSpace.s8),
          Text(
            [
              l10n.settingSheetDefault(
                settingValueText(l10n, s, s.defaultValue),
              ),
              if (s.min != null && s.max != null)
                l10n.settingSheetRange(_number(s.min), _number(s.max)),
            ].join(' · '),
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          if (_problem case final problem?) ...[
            const SizedBox(height: TokenSpace.s12),
            ErrorMessage(problem),
          ],
          const SizedBox(height: TokenSpace.s20),
          Row(
            children: [
              Expanded(
                child: OutlinedButton(
                  onPressed: _busy ? null : () => _save(reset: true),
                  child: Text(l10n.settingSheetReset),
                ),
              ),
              const SizedBox(width: TokenSpace.s12),
              Expanded(
                child: GradientButton(
                  label: l10n.settingSheetDone,
                  busy: _busy,
                  onPressed: _save,
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _control(AppLocalizations l10n) {
    final s = _setting;
    if (s.type == SettingValueType.boolean) {
      return GlassCard(
        padding: EdgeInsets.zero,
        child: SwitchListTile(
          title: Text(_value == true ? l10n.settingOn : l10n.settingOff),
          value: _value == true,
          onChanged: (on) => setState(() => _value = on),
        ),
      );
    }
    if (s.type == SettingValueType.choice) {
      return GlassCard(
        padding: EdgeInsets.zero,
        child: Column(
          children: [
            for (final choice in s.choices ?? const <String>[])
              ListTile(
                title: Text(choiceText(choice)),
                selected: _value == choice,
                trailing: _value == choice
                    ? const Icon(
                        LucideIcons.check,
                        color: TokenColors.accentLight,
                      )
                    : null,
                onTap: () => setState(() => _value = choice),
              ),
          ],
        ),
      );
    }
    assert(_typed, 'every kind of setting has a control');
    final number =
        s.type == SettingValueType.integer ||
        s.type == SettingValueType.decimal;
    return TextField(
      controller: _text,
      autofocus: true,
      keyboardType: number
          ? TextInputType.numberWithOptions(
              decimal: s.type == SettingValueType.decimal,
            )
          : TextInputType.text,
      inputFormatters: [
        if (s.type == SettingValueType.integer)
          FilteringTextInputFormatter.digitsOnly,
      ],
      decoration: InputDecoration(
        labelText: s.title,
        helperText: switch (s.type) {
          SettingValueType.numbers => l10n.settingSheetNumbersHint,
          SettingValueType.steps => l10n.settingSheetStepsHint,
          _ => null,
        },
      ),
    );
  }
}

/// A setting's description without its spec references, which mean nothing
/// on a phone.
String? plainDescription(String? text) => text
    ?.replaceAll(RegExp(r'\s*\((?:FR-|SPEC|§|Appendix|D\d)[^)]*\)'), '')
    .trim();
