import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../../api/api_problem.dart';
import '../../../api/api_providers.dart';
import '../../../api/generated/relentless_api.dart';
import '../../../l10n/app_localizations.dart';
import '../../../theme/tokens.g.dart';
import '../../../ui/gradient_button.dart';
import '../../../ui/section_label.dart';
import 'device_days.dart';

/// Corrects a day's device figure by hand (FR-HIST-04): replace it, add to
/// it ("the watch was in the golf bag"), or ignore it, always with a reason;
/// or remove a correction, which brings the device value back. Overrides are
/// separate from the synced data, so they survive re-syncs.
class DeviceOverrideSheet extends ConsumerStatefulWidget {
  const DeviceOverrideSheet({super.key, required this.day});

  final DeviceDayView day;

  static Future<void> show(BuildContext context, DeviceDayView day) =>
      showModalBottomSheet<void>(
        context: context,
        isScrollControlled: true,
        useSafeArea: true,
        builder: (_) => DeviceOverrideSheet(day: day),
      );

  @override
  ConsumerState<DeviceOverrideSheet> createState() =>
      _DeviceOverrideSheetState();
}

class _DeviceOverrideSheetState extends ConsumerState<DeviceOverrideSheet> {
  var _metric = OverrideRequestMetric.steps;
  var _mode = OverrideRequestMode.add;
  final _value = TextEditingController();
  final _reason = TextEditingController();
  bool _busy = false;
  String? _valueError;
  String? _reasonError;

  @override
  void dispose() {
    _value.dispose();
    _reason.dispose();
    super.dispose();
  }

  EffectiveValue get _figure => _metric == OverrideRequestMetric.steps
      ? widget.day.steps
      : widget.day.activeKcal;

  OverrideResultOverrideMetric get _viewMetric =>
      _metric == OverrideRequestMetric.steps
      ? OverrideResultOverrideMetric.steps
      : OverrideResultOverrideMetric.activeKcal;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final number = NumberFormat.decimalPattern();
    String shown(num? value) =>
        value == null ? l10n.adjustNothing : number.format(value.round());
    final existing = widget.day.of(_viewMetric);
    final date = DateFormat('EEE d MMM')
        .format(DateTime.parse(widget.day.date));

    return Padding(
      padding: EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s16,
        TokenLayout.screenPaddingX,
        TokenSpace.s24 + MediaQuery.viewInsetsOf(context).bottom,
      ),
      child: SingleChildScrollView(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          mainAxisSize: MainAxisSize.min,
          children: [
            Text(l10n.adjustTitle(date), style: TokenText.title),
            const SizedBox(height: TokenSpace.s12),
            Wrap(
              spacing: TokenSpace.s8,
              children: [
                for (final (metric, label) in [
                  (OverrideRequestMetric.steps, l10n.adjustSteps),
                  (OverrideRequestMetric.activeKcal, l10n.adjustActiveKcal),
                ])
                  ChoiceChip(
                    label: Text(label),
                    selected: _metric == metric,
                    onSelected: (_) => setState(() => _metric = metric),
                  ),
              ],
            ),
            const SizedBox(height: TokenSpace.s12),
            Text(
              l10n.adjustInEffect(shown(_figure.value)),
              style: TokenText.body,
            ),
            Text(
              '${l10n.adjustFromWatch(shown(_figure.device))} · '
              '${l10n.adjustLogged(shown(_figure.logged))}',
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
            if (existing.isNotEmpty) ...[
              const SizedBox(height: TokenSpace.s16),
              SectionLabel(l10n.adjustYours),
              for (final o in existing)
                ListTile(
                  contentPadding: EdgeInsets.zero,
                  title: Text(_describe(l10n, number, o)),
                  trailing: TextButton(
                    onPressed: _busy ? null : () => _remove(o),
                    child: Text(l10n.adjustRemove),
                  ),
                ),
            ],
            const SizedBox(height: TokenSpace.s16),
            Wrap(
              spacing: TokenSpace.s8,
              children: [
                for (final (mode, label) in [
                  (OverrideRequestMode.add, l10n.adjustModeAdd),
                  (OverrideRequestMode.replace, l10n.adjustModeReplace),
                  (OverrideRequestMode.exclude, l10n.adjustModeExclude),
                ])
                  ChoiceChip(
                    label: Text(label),
                    selected: _mode == mode,
                    onSelected: (_) => setState(() => _mode = mode),
                  ),
              ],
            ),
            if (_mode != OverrideRequestMode.exclude) ...[
              const SizedBox(height: TokenSpace.s12),
              TextField(
                controller: _value,
                keyboardType: const TextInputType.numberWithOptions(),
                decoration: InputDecoration(
                  labelText: _mode == OverrideRequestMode.add
                      ? l10n.adjustAmount
                      : l10n.adjustValue,
                  errorText: _valueError,
                ),
              ),
            ],
            const SizedBox(height: TokenSpace.s12),
            TextField(
              controller: _reason,
              maxLength: 300,
              decoration: InputDecoration(
                labelText: l10n.adjustReason,
                hintText: l10n.adjustReasonHint,
                errorText: _reasonError,
              ),
            ),
            const SizedBox(height: TokenSpace.s12),
            GradientButton(
              label: l10n.adjustSave,
              busy: _busy,
              onPressed: _save,
            ),
          ],
        ),
      ),
    );
  }

  String _describe(AppLocalizations l10n, NumberFormat number, OverrideView o) {
    final reason = o.reason ?? '';
    final value = o.value == null ? '' : number.format(o.value!.round());
    return switch (o.mode) {
      OverrideResultOverrideMode.replace => l10n.adjustReplaced(value, reason),
      OverrideResultOverrideMode.add => l10n.adjustAdded(value, reason),
      _ => l10n.adjustExcluded(reason),
    };
  }

  Future<void> _save() async {
    final l10n = AppLocalizations.of(context);
    final value = _mode == OverrideRequestMode.exclude
        ? null
        : num.tryParse(_value.text.replaceAll(',', '').trim());
    setState(() {
      _valueError = _mode != OverrideRequestMode.exclude && value == null
          ? l10n.adjustValueNeeded
          : null;
      _reasonError = _reason.text.trim().isEmpty
          ? l10n.adjustReasonNeeded
          : null;
    });
    if (_valueError != null || _reasonError != null) return;
    await _change(
      () => ref
          .read(apiProvider)
          .overrides
          .postOverrides(
            body: OverrideRequest(
              date: widget.day.date,
              metric: _metric,
              mode: _mode,
              value: value,
              reason: _reason.text.trim(),
            ),
          ),
      l10n.adjustSaved,
    );
  }

  Future<void> _remove(OverrideView o) => _change(
    () => ref.read(apiProvider).overrides.deleteOverridesById(id: o.id!),
    AppLocalizations.of(context).adjustRemoved,
  );

  Future<void> _change(Future<Object?> Function() call, String done) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() => _busy = true);
    try {
      await call();
      ref.invalidate(recentDeviceDaysProvider);
      if (mounted) Navigator.pop(context);
      messenger.showSnackBar(SnackBar(content: Text(done)));
    } catch (error) {
      if (mounted) setState(() => _busy = false);
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }
}
