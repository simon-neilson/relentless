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
import '../log/day_data.dart';
import 'structure/catalog_settings.dart';

const _protein = 'macros.defaultProteinShare';
const _fat = 'macros.defaultFatShare';
const _fibre = 'macros.fibrePerThousandKcal';

/// The default macro split's settings, in the server's list.
const defaultMacroKeys = [_protein, _fat, _fibre];

/// Default macro targets (FR-TRD-17, D78): for a macro with no goal of its
/// own, Today's bar fills against these shares of the day's calorie budget,
/// and carbs get what's left. A goal of the person's own always wins.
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

  int? get _carbs {
    final protein = int.tryParse(_proteinText.text.trim());
    final fat = int.tryParse(_fatText.text.trim());
    if (protein == null || fat == null) return null;
    return (100 - protein - fat).clamp(0, 100);
  }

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
      await ref.read(apiProvider).settings.patchSettings(body: body);
      if (!mounted) return;
      refreshSettingCopies(ref);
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

  Widget _field(
    String key,
    TextEditingController controller,
    String label,
    String suffix,
  ) => TextField(
    key: ValueKey('defaultMacros-$key'),
    controller: controller,
    keyboardType: const TextInputType.numberWithOptions(decimal: true),
    inputFormatters: [FilteringTextInputFormatter.allow(RegExp(r'[0-9.]'))],
    onChanged: (_) => setState(() {}),
    decoration: InputDecoration(labelText: label, suffixText: suffix),
  );

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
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
          Text(l10n.defaultMacrosTitle, style: TokenText.title),
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.defaultMacrosBody,
            style: TokenText.body.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s16),
          _field(
            'protein',
            _proteinText,
            l10n.defaultMacrosProtein,
            l10n.defaultMacrosOfBudget,
          ),
          const SizedBox(height: TokenSpace.s12),
          _field(
            'fat',
            _fatText,
            l10n.defaultMacrosFat,
            l10n.defaultMacrosOfBudget,
          ),
          const SizedBox(height: TokenSpace.s12),
          Text(
            _carbs == null ? '' : l10n.defaultMacrosCarbs(_carbs!),
            key: const ValueKey('defaultMacros-carbs'),
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s12),
          _field(
            'fibre',
            _fibreText,
            l10n.defaultMacrosFibre,
            l10n.defaultMacrosFibreUnit,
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
                  key: const ValueKey('defaultMacros-save'),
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
}
