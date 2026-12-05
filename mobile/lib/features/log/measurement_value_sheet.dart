import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/gradient_button.dart';
import 'favourites.dart';

/// Asks for today's number of a measurement you log often, in its unit, with
/// the last one filled in; null when the sheet is closed.
Future<num?> askMeasurementValue(BuildContext context, Favourite measure) =>
    showAppSheet<num>(
      context: context,
      isScrollControlled: true,
      builder: (context) => MeasurementValueSheet(measure: measure),
    );

/// One number for a measurement chip: the field starts at the last value,
/// selected, so typing replaces it and Save logs it straight away.
class MeasurementValueSheet extends StatefulWidget {
  const MeasurementValueSheet({super.key, required this.measure});

  final Favourite measure;

  @override
  State<MeasurementValueSheet> createState() => _MeasurementValueSheetState();
}

class _MeasurementValueSheetState extends State<MeasurementValueSheet> {
  late final _value = () {
    final last = widget.measure.last;
    final text = last == null
        ? ''
        : last == last.roundToDouble()
        ? '${last.round()}'
        : '$last';
    return TextEditingController(text: text)
      ..selection = TextSelection(baseOffset: 0, extentOffset: text.length);
  }();

  @override
  void dispose() {
    _value.dispose();
    super.dispose();
  }

  num? get _typed => num.tryParse(_value.text.trim().replaceAll(',', '.'));

  void _save() {
    final value = _typed;
    if (value != null) Navigator.of(context).pop(value);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s20,
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(widget.measure.name, style: TokenText.title),
              const SizedBox(height: TokenSpace.s16),
              TextField(
                key: const ValueKey('measurementValue'),
                controller: _value,
                autofocus: true,
                keyboardType: const TextInputType.numberWithOptions(
                  decimal: true,
                  signed: true,
                ),
                textInputAction: TextInputAction.done,
                onChanged: (_) => setState(() {}),
                onSubmitted: (_) => _save(),
                decoration: InputDecoration(
                  labelText: l10n.logMeasurementValue,
                  suffixText: widget.measure.unit,
                ),
              ),
            ],
          ),
        ),
        BottomActionBar(
          child: GradientButton(
            label: l10n.logMeasurementSave,
            onPressed: _typed == null ? null : _save,
          ),
        ),
      ],
    );
  }
}
