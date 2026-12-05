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
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../stats/balance_words.dart';
import '../stats/body_units.dart';
import '../stats/stats_format.dart';
import '../today/today_data.dart';
import '../trends/body_energy_chart.dart';
import '../trends/trends_data.dart';
import '../trends/trends_screen.dart';

/// The engine settings, the set in effect and the earlier ones (FR-ENG-01,
/// FR-ENG-04).
final calcProfilesProvider = FutureProvider.autoDispose<ProfilesResponse>(
  (ref) => ref.watch(apiProvider).calculations.getCalcProfiles(),
  retry: (_, _) => null,
);

/// Advanced → Calculations (SPEC §5.8): every engine setting with its plain
/// description (FR-ENG-01). Change any of them, then preview the body and
/// energy chart with the settings now and with your changes, one above the
/// other, for any period, before saving (FR-ENG-02). Earlier sets can be
/// brought back (FR-ENG-04).
class CalculationsScreen extends ConsumerStatefulWidget {
  const CalculationsScreen({super.key});

  @override
  ConsumerState<CalculationsScreen> createState() => _CalculationsScreenState();
}

class _CalculationsScreenState extends ConsumerState<CalculationsScreen> {
  /// Changes not saved yet, keyed by setting. A null value means the default.
  final _changes = <String, Object?>{};
  PreviewResponse? _preview;
  bool _busy = false;
  String? _error;

  Future<void> _run(Future<void> Function() action) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await action();
    } on Object catch (error) {
      if (mounted) {
        setState(
          () =>
              _error = ApiProblem.from(error)
                  .message(AppLocalizations.of(context)),
        );
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _previewChanges() => _run(() async {
    final window = ref.read(trendRangeProvider).window;
    final preview = await ref
        .read(apiProvider)
        .calculations
        .postCalcProfilesPreview(
          body: PreviewRequest(changes: Map.of(_changes), window: window),
        );
    setState(() => _preview = preview);
  });

  Future<void> _save() async {
    final l10n = AppLocalizations.of(context);
    final label = await showDialog<String>(
      context: context,
      builder: (context) => _LabelDialog(l10n: l10n),
    );
    if (label == null) return;
    await _run(() async {
      await ref
          .read(apiProvider)
          .calculations
          .postCalcProfiles(
            body: SaveRequest(
              changes: Map.of(_changes),
              label: label.trim().isEmpty ? null : label.trim(),
            ),
          );
      _afterSave();
    });
  }

  Future<void> _apply(Profile profile) async {
    final l10n = AppLocalizations.of(context);
    final yes = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.calcSwitchBackTitle),
        content: Text(l10n.calcSwitchBackBody),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: Text(l10n.cancel),
          ),
          TextButton(
            onPressed: () => Navigator.pop(context, true),
            child: Text(l10n.calcSwitchBack),
          ),
        ],
      ),
    );
    if (yes != true) return;
    await _run(() async {
      await ref
          .read(apiProvider)
          .calculations
          .postCalcProfilesByIdApply(id: profile.id!);
      _afterSave();
    });
  }

  /// Every figure in the app is worked out again with the new settings.
  void _afterSave() {
    _changes.clear();
    _preview = null;
    ref
      ..invalidate(calcProfilesProvider)
      ..invalidate(bodyEnergyProvider)
      ..invalidate(dayStatsProvider)
      ..invalidate(cutoffHourProvider);
    if (mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(AppLocalizations.of(context).calcSaved)),
      );
    }
  }

  void _change(SettingValue setting, Object? value) {
    setState(() {
      if (_same(value, setting.value)) {
        _changes.remove(setting.key);
      } else {
        _changes[setting.key!] = value;
      }
      _preview = null;
    });
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final profiles = ref.watch(calcProfilesProvider);
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          backgroundColor: Colors.transparent,
          title: Text(l10n.calcTitle, style: TokenText.title),
        ),
        body: switch (profiles) {
          AsyncData(:final value) => _body(context, l10n, value),
          AsyncError(:final error) => Padding(
            padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                TextButton(
                  onPressed: () => ref.invalidate(calcProfilesProvider),
                  child: Text(l10n.tryAgain),
                ),
              ],
            ),
          ),
          _ => const Center(child: CircularProgressIndicator()),
        },
      ),
    );
  }

  Widget _body(
    BuildContext context,
    AppLocalizations l10n,
    ProfilesResponse response,
  ) {
    final settings = response.settings ?? const <SettingValue>[];
    final groups = <String, List<SettingValue>>{};
    for (final setting in settings) {
      groups.putIfAbsent(_group(l10n, setting.key!), () => []).add(setting);
    }
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s8,
        TokenLayout.screenPaddingX,
        TokenSpace.s28,
      ).clearSystemBar(context),
      children: [
        Text(
          l10n.calcIntro,
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
        const SizedBox(height: TokenLayout.cardGap),
        for (final MapEntry(key: group, value: items) in groups.entries) ...[
          SectionLabel(group),
          const SizedBox(height: TokenSpace.s8),
          GlassCard(
            padding: EdgeInsets.zero,
            child: Column(
              children: [
                for (final (index, setting) in items.indexed) ...[
                  if (index > 0) const Divider(height: 1),
                  _SettingRow(
                    setting: setting,
                    draft: _changes.containsKey(setting.key)
                        ? _changes[setting.key]
                        : setting.value,
                    changed: _changes.containsKey(setting.key),
                    onChanged: (value) => _change(setting, value),
                  ),
                ],
              ],
            ),
          ),
          const SizedBox(height: TokenLayout.cardGap),
        ],
        if (_error != null) ...[
          ErrorMessage(_error!),
          const SizedBox(height: TokenSpace.s12),
        ],
        if (_changes.isNotEmpty) ...[
          const PeriodPicker(),
          const SizedBox(height: TokenSpace.s12),
          GradientButton(
            label: _preview == null ? l10n.calcPreview : l10n.calcPreviewAgain,
            busy: _busy,
            onPressed: _previewChanges,
          ),
          const SizedBox(height: TokenSpace.s8),
          TextButton(
            onPressed: _busy
                ? null
                : () => setState(() {
                    _changes.clear();
                    _preview = null;
                  }),
            child: Text(l10n.calcDiscard),
          ),
        ],
        if (_preview != null) ...[
          const SizedBox(height: TokenLayout.cardGap),
          _PreviewCard(preview: _preview!),
          const SizedBox(height: TokenSpace.s12),
          GradientButton(label: l10n.calcSave, busy: _busy, onPressed: _save),
        ],
        const SizedBox(height: TokenSpace.s24),
        SectionLabel(l10n.calcHistory),
        const SizedBox(height: TokenSpace.s8),
        _History(response: response, onApply: _busy ? null : _apply),
      ],
    );
  }

  static String _group(AppLocalizations l10n, String key) =>
      switch (key.split('.').first) {
        'day' => l10n.calcGroupDays,
        'trend' => l10n.calcGroupTrend,
        'bmr' => l10n.calcGroupBmr,
        'energy' => l10n.calcGroupEnergy,
        _ => l10n.calcGroupActivity,
      };
}

bool _same(Object? a, Object? b) {
  if (a is num && b is num) return a == b;
  return a == b;
}

class _SettingRow extends StatelessWidget {
  const _SettingRow({
    required this.setting,
    required this.draft,
    required this.changed,
    required this.onChanged,
  });

  final SettingValue setting;
  final Object? draft;
  final bool changed;
  final ValueChanged<Object?> onChanged;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final shown = draft == null ? l10n.workingNotSet : '$draft';
    final defaultShown = setting.defaultValue == null
        ? l10n.workingNotSet
        : '${setting.defaultValue}';
    return ListTile(
      title: Text(setting.description ?? setting.key!, style: TokenText.bodyS),
      subtitle: Text(
        '${setting.key} · ${l10n.calcDefault(defaultShown)}',
        style: TokenText.caption.copyWith(color: TokenColors.textMuted),
      ),
      trailing: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (changed)
            const Padding(
              padding: EdgeInsets.only(right: 6),
              child: Icon(
                LucideIcons.pencil,
                size: 14,
                color: TokenColors.accentLight,
              ),
            ),
          Text(
            shown,
            style: TokenText.bodyS.copyWith(
              fontWeight: FontWeight.w600,
              color: changed
                  ? TokenColors.accentLight
                  : TokenColors.textPrimary,
            ),
          ),
        ],
      ),
      onTap: () async {
        final result = await showDialog<_Choice>(
          context: context,
          builder: (context) => _EditDialog(setting: setting, current: draft),
        );
        if (result != null) onChanged(result.value);
      },
    );
  }
}

/// The value chosen in the edit dialog; a null value means not set.
class _Choice {
  const _Choice(this.value);

  final Object? value;
}

class _EditDialog extends StatefulWidget {
  const _EditDialog({required this.setting, required this.current});

  final SettingValue setting;
  final Object? current;

  @override
  State<_EditDialog> createState() => _EditDialogState();
}

class _EditDialogState extends State<_EditDialog> {
  late final _text = TextEditingController(
    text: widget.current == null ? '' : '${widget.current}',
  );
  late Object? _choice = widget.current;
  String? _problem;

  @override
  void dispose() {
    _text.dispose();
    super.dispose();
  }

  void _done() {
    final l10n = AppLocalizations.of(context);
    final s = widget.setting;
    if (s.type == SettingValueType.choice) {
      Navigator.pop(context, _Choice(_choice));
      return;
    }
    final text = _text.text.trim();
    if (text.isEmpty && (s.nullable ?? false)) {
      Navigator.pop(context, const _Choice(null));
      return;
    }
    final number = s.type == SettingValueType.integer
        ? int.tryParse(text)
        : num.tryParse(text);
    if (number == null) {
      setState(
        () => _problem = s.type == SettingValueType.integer
            ? l10n.calcWholeNumber
            : l10n.calcNumber,
      );
      return;
    }
    if ((s.min != null && number < s.min!) ||
        (s.max != null && number > s.max!)) {
      setState(() => _problem = l10n.calcRange('${s.min}', '${s.max}'));
      return;
    }
    Navigator.pop(context, _Choice(number));
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final s = widget.setting;
    return AlertDialog(
      title: Text(s.key!, style: TokenText.title),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(s.description ?? '', style: TokenText.bodyS),
          const SizedBox(height: TokenSpace.s12),
          if (s.type == SettingValueType.choice)
            RadioGroup<Object?>(
              groupValue: _choice,
              onChanged: (value) => setState(() => _choice = value),
              child: Column(
                children: [
                  for (final choice in s.choices ?? const <String>[])
                    RadioListTile<Object?>(value: choice, title: Text(choice)),
                ],
              ),
            )
          else
            TextField(
              controller: _text,
              autofocus: true,
              keyboardType: const TextInputType.numberWithOptions(
                decimal: true,
                signed: true,
              ),
              decoration: InputDecoration(
                labelText: l10n.calcValue,
                helperText: [
                  if (s.min != null && s.max != null)
                    l10n.calcRange('${s.min}', '${s.max}'),
                  if (s.nullable ?? false) l10n.calcLeaveEmpty,
                ].join(' · '),
                errorText: _problem,
              ),
              onSubmitted: (_) => _done(),
            ),
        ],
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context, _Choice(s.defaultValue)),
          child: Text(l10n.calcUseDefault),
        ),
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: Text(l10n.cancel),
        ),
        TextButton(onPressed: _done, child: Text(l10n.calcDone)),
      ],
    );
  }
}

/// The chart with the settings now and with the changes, one above the other,
/// and the headline figures side by side (FR-ENG-02).
class _PreviewCard extends ConsumerWidget {
  const _PreviewCard({required this.preview});

  final PreviewResponse preview;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // Weights in the body-weight unit (FR-MEAS-02).
    final body = ref.watch(bodyWeightUnitProvider);
    final weightUnit = body.symbol(l10n);
    final now = bodyEnergyIn(preview.current!, body);
    final proposed = bodyEnergyIn(preview.proposed!, body);
    final labels = ChartLabels(
      leftUnit: l10n.chartLeftUnit(weightUnit),
      rightUnit: l10n.kcal,
      startBmr: l10n.startBmr,
      newLow: l10n.newLow,
    );
    Widget chart(String title, ChartResponse c) =>
        _chart(l10n, title, c, labels, weightUnit);
    return GlassCard(
      hero: true,
      padding: const EdgeInsets.fromLTRB(12, 16, 12, 16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          chart(l10n.calcNow, now),
          const SizedBox(height: TokenSpace.s12),
          chart(l10n.calcWithChanges, proposed),
          const SizedBox(height: TokenSpace.s12),
          _table(l10n, now, proposed),
        ],
      ),
    );
  }

  static Widget _chart(
    AppLocalizations l10n,
    String title,
    ChartResponse c,
    ChartLabels labels,
    String weightUnit,
  ) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      SectionLabel(title),
      const SizedBox(height: TokenSpace.s4),
      BodyEnergyChart(
        chart: c,
        lines: {...ChartLine.values},
        labels: labels,
        height: 190,
        semanticLabel: l10n.chartSemantics(
          StatsFormat.oneDp(c.summary?.weightTrend),
          StatsFormat.change(c.summary?.weightChange),
          StatsFormat.oneDp(c.summary?.waistTrend),
          StatsFormat.change(c.summary?.waistChange),
          balanceInWords(l10n, c.summary?.balanceSmoothed),
          StatsFormat.whole(c.summary?.bmr),
          weightUnit,
        ),
      ),
    ],
  );

  /// The figures now and with the changes, the changed ones picked out.
  static Widget _table(
    AppLocalizations l10n,
    ChartResponse now,
    ChartResponse proposed,
  ) {
    final rows = [
      (l10n.estimatedBmrShort, now.summary?.bmr, proposed.summary?.bmr, true),
      (
        l10n.smoothedDeficit,
        now.summary?.balanceSmoothed,
        proposed.summary?.balanceSmoothed,
        true,
      ),
      (
        l10n.weightTrend,
        now.summary?.weightTrend,
        proposed.summary?.weightTrend,
        false,
      ),
      (
        l10n.waistTrend,
        now.summary?.waistTrend,
        proposed.summary?.waistTrend,
        false,
      ),
    ];
    return Table(
      columnWidths: const {
        0: FlexColumnWidth(2),
        1: FlexColumnWidth(),
        2: FlexColumnWidth(),
      },
      children: [
        TableRow(
          children: [
            const SizedBox(),
            Text(
              l10n.calcNow,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
            Text(
              l10n.calcNew,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ),
        for (final (label, a, b, kcal) in rows)
          TableRow(
            children: [
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 4),
                child: Text(label, style: TokenText.bodyS),
              ),
              Text(
                kcal ? StatsFormat.whole(a) : StatsFormat.oneDp(a),
                style: TokenText.bodyS,
              ),
              Text(
                kcal ? StatsFormat.whole(b) : StatsFormat.oneDp(b),
                style: TokenText.bodyS.copyWith(
                  fontWeight: FontWeight.w600,
                  color: a == b
                      ? TokenColors.textPrimary
                      : TokenColors.accentLight,
                ),
              ),
            ],
          ),
      ],
    );
  }
}

class _History extends StatelessWidget {
  const _History({required this.response, required this.onApply});

  final ProfilesResponse response;
  final ValueChanged<Profile>? onApply;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final history = response.history ?? const <Profile>[];
    final dates = DateFormat('d MMM yyyy, h:mm a', 'en_AU');
    if (history.isEmpty) {
      return Text(
        l10n.calcNoHistory,
        style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
      );
    }
    return GlassCard(
      padding: EdgeInsets.zero,
      child: Column(
        children: [
          for (final (index, profile) in history.indexed) ...[
            if (index > 0) const Divider(height: 1),
            ListTile(
              title: Text(
                (profile.label ?? '').isEmpty
                    ? l10n.calcUnnamed
                    : profile.label!,
                style: TokenText.bodyS,
              ),
              subtitle: Text(
                profile.lastUsedAt == null
                    ? profile.hash ?? ''
                    : l10n.calcLastUsed(
                        dates.format(profile.lastUsedAt!.toLocal()),
                      ),
                style: TokenText.caption.copyWith(color: TokenColors.textMuted),
              ),
              trailing: (profile.active ?? false)
                  ? Text(
                      l10n.calcInEffect,
                      style: TokenText.caption.copyWith(
                        color: TokenColors.accentLight,
                        fontWeight: FontWeight.w600,
                      ),
                    )
                  : TextButton(
                      onPressed: onApply == null
                          ? null
                          : () => onApply!(profile),
                      child: Text(l10n.calcSwitchBack),
                    ),
            ),
          ],
        ],
      ),
    );
  }
}

class _LabelDialog extends StatefulWidget {
  const _LabelDialog({required this.l10n});

  final AppLocalizations l10n;

  @override
  State<_LabelDialog> createState() => _LabelDialogState();
}

class _LabelDialogState extends State<_LabelDialog> {
  final _text = TextEditingController();

  @override
  void dispose() {
    _text.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = widget.l10n;
    return AlertDialog(
      title: Text(l10n.calcSaveTitle),
      content: TextField(
        controller: _text,
        maxLength: 80,
        decoration: InputDecoration(
          labelText: l10n.calcLabel,
          helperText: l10n.calcLabelHelp,
        ),
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: Text(l10n.cancel),
        ),
        TextButton(
          onPressed: () => Navigator.pop(context, _text.text),
          child: Text(l10n.calcSave),
        ),
      ],
    );
  }
}
