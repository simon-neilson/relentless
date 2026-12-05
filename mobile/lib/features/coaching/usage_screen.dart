import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../coach/context_sections.dart' show taskLabel;
import 'coach_data.dart';

/// Asks for every call kept rather than one month.
const usageAllTime = 'all';

/// AI use for a period: a yyyy-MM month, [usageAllTime], or null for this month.
final usageProvider = FutureProvider.autoDispose.family<UsageResponse, String?>(
  (ref, period) => ref
      .watch(apiProvider)
      .usage
      .getUsage(
        month: period == usageAllTime ? null : period,
        allTime: period == usageAllTime ? true : null,
      ),
  retry: (_, _) => null,
);

enum _Period { thisMonth, lastMonth, allTime }

/// What the AI costs, by task (FR-AI-05), and the monthly budget (FR-SET-04).
///
/// The budget starts again each month, but the use it counted is kept: the
/// history lists every month, so a new month never looks like a wipe.
class UsageScreen extends ConsumerStatefulWidget {
  const UsageScreen({super.key});

  @override
  ConsumerState<UsageScreen> createState() => _UsageScreenState();
}

class _UsageScreenState extends ConsumerState<UsageScreen> {
  /// A yyyy-MM month, [usageAllTime], or null for this month.
  String? _period;

  static String _monthKey(DateTime month) =>
      '${month.year}-${month.month.toString().padLeft(2, '0')}';

  String get _lastMonth {
    final now = DateTime.now();
    return _monthKey(DateTime(now.year, now.month - 1));
  }

  String get _thisMonth => _monthKey(DateTime.now());

  Set<_Period> get _segment => switch (_period) {
    null => {_Period.thisMonth},
    usageAllTime => {_Period.allTime},
    final month when month == _thisMonth => {_Period.thisMonth},
    final month when month == _lastMonth => {_Period.lastMonth},
    _ => {},
  };

  void _show(String? period) =>
      setState(() => _period = period == _thisMonth ? null : period);

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final usage = ref.watch(usageProvider(_period));
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          backgroundColor: Colors.transparent,
          title: Text(l10n.profileUsage),
        ),
        body: SafeArea(
          top: false,
          child: ListView(
            padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
            children: switch (usage) {
              AsyncData(:final value) => [
                _BudgetCard(usage: value, onChanged: _refresh),
                const SizedBox(height: TokenLayout.cardGap),
                _HistoryCard(
                  months: value.months ?? const [],
                  selected: _period ?? _thisMonth,
                  onSelected: _show,
                ),
                const SizedBox(height: TokenLayout.cardGap),
                SegmentedButton<_Period>(
                  emptySelectionAllowed: true,
                  showSelectedIcon: false,
                  segments: [
                    ButtonSegment(
                      value: _Period.thisMonth,
                      label: Text(l10n.usageThisMonth),
                    ),
                    ButtonSegment(
                      value: _Period.lastMonth,
                      label: Text(l10n.usageLastMonth),
                    ),
                    ButtonSegment(
                      value: _Period.allTime,
                      label: Text(l10n.usageAllTime),
                    ),
                  ],
                  selected: _segment,
                  onSelectionChanged: (choice) {
                    if (choice.isEmpty) return;
                    _show(switch (choice.first) {
                      _Period.thisMonth => null,
                      _Period.lastMonth => _lastMonth,
                      _Period.allTime => usageAllTime,
                    });
                  },
                ),
                const SizedBox(height: TokenLayout.cardGap),
                _TasksCard(
                  usage: value,
                  period: _periodLabel(l10n, _period),
                  thisMonth: _period == null,
                ),
                if (value.cache?.isNotEmpty ?? false) ...[
                  const SizedBox(height: TokenLayout.cardGap),
                  _SavingsCard(
                    savings: value.cache!,
                    period: _periodLabel(l10n, _period),
                  ),
                ],
                if (value.ownAi?.isNotEmpty ?? false) ...[
                  const SizedBox(height: TokenLayout.cardGap),
                  _OwnAiCard(
                    used: value.ownAi!,
                    period: _periodLabel(l10n, _period),
                  ),
                ],
              ],
              AsyncError(:final error) => [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                TextButton(onPressed: _refresh, child: Text(l10n.tryAgain)),
              ],
              _ => [const Center(child: CircularProgressIndicator())],
            },
          ),
        ),
      ),
    );
  }

  void _refresh() {
    ref.invalidate(usageProvider);
    ref.invalidate(todayBriefingProvider);
  }
}

/// The period's name: "November 2026", "All time", or "This month".
String _periodLabel(AppLocalizations l10n, String? period) => switch (period) {
  null => l10n.usageThisMonth,
  usageAllTime => l10n.usageAllTime,
  final month => _monthName(month),
};

/// A yyyy-MM month as "November 2026".
String _monthName(String month) {
  final parsed = DateTime.tryParse('$month-01');
  return parsed == null ? month : DateFormat.yMMMM().format(parsed);
}

class _BudgetCard extends ConsumerWidget {
  const _BudgetCard({required this.usage, required this.onChanged});

  final UsageResponse usage;
  final VoidCallback onChanged;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final budget = usage.budget;
    final percent = budget?.percentUsed ?? 0;
    final state = budget?.state?.toJson();
    return GlassCard(
      hero: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SectionLabel(l10n.usageBudgetTitle),
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.usageSpentOf(_aud(budget?.spentAud), _aud(budget?.limitAud)),
            style: TokenText.displayM,
          ),
          const SizedBox(height: TokenSpace.s10),
          Semantics(
            label: l10n.usagePercent(percent),
            child: ClipRRect(
              borderRadius: BorderRadius.circular(TokenRadius.pill),
              child: LinearProgressIndicator(
                value: (percent / 100).clamp(0.0, 1.0),
                minHeight: 8,
                backgroundColor: TokenColors.surfaceTrack,
                color: state == 'OK'
                    ? TokenColors.accentBlue
                    : TokenColors.statusWarning,
              ),
            ),
          ),
          const SizedBox(height: TokenSpace.s8),
          Text(switch (state) {
            'PAUSED' => l10n.usagePaused(budget?.resetsOn ?? ''),
            'WARNING' => l10n.coachBudgetWarning(percent),
            _ => l10n.usageResets(budget?.resetsOn ?? ''),
          }, style: TokenText.bodyS.copyWith(color: TokenColors.textMuted)),
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton(
              onPressed: () => _change(context, ref, budget?.limitAud),
              child: Text(l10n.usageChangeBudget),
            ),
          ),
        ],
      ),
    );
  }

  Future<void> _change(
    BuildContext context,
    WidgetRef ref,
    num? current,
  ) async {
    final l10n = AppLocalizations.of(context);
    final value = await showDialog<num>(
      context: context,
      builder: (_) => _BudgetDialog(current: current),
    );
    if (value == null || value < 0 || value > 1000) return;
    try {
      await ref
          .read(apiProvider)
          .settings
          .patchSettings(body: {'ai.monthlyBudgetAud': JsonNode(value)});
      onChanged();
    } on Object catch (error) {
      if (!context.mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }
}

class _BudgetDialog extends StatefulWidget {
  const _BudgetDialog({required this.current});

  final num? current;

  @override
  State<_BudgetDialog> createState() => _BudgetDialogState();
}

class _BudgetDialogState extends State<_BudgetDialog> {
  late final _amount = TextEditingController(
    text: widget.current == null ? '' : _plain(widget.current!),
  );

  @override
  void dispose() {
    _amount.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AlertDialog(
      title: Text(l10n.usageChangeBudget),
      content: TextField(
        controller: _amount,
        autofocus: true,
        keyboardType: const TextInputType.numberWithOptions(decimal: true),
        decoration: InputDecoration(
          prefixText: 'A\$ ',
          helperText: l10n.usageBudgetHelp,
        ),
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: Text(l10n.cancel),
        ),
        TextButton(
          onPressed: () =>
              Navigator.pop(context, num.tryParse(_amount.text.trim())),
          child: Text(l10n.usageSave),
        ),
      ],
    );
  }
}

class _TasksCard extends StatelessWidget {
  const _TasksCard({
    required this.usage,
    required this.period,
    required this.thisMonth,
  });

  final UsageResponse usage;

  /// The period shown, such as "November 2026".
  final String period;

  /// Whether the period is the current month.
  final bool thisMonth;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final tasks = usage.tasks ?? const <TaskSpend>[];
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SectionLabel(l10n.usageByTaskIn(period)),
          const SizedBox(height: TokenSpace.s8),
          if (tasks.isEmpty)
            Text(
              thisMonth ? l10n.usageNone : l10n.usageNoneThen,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            )
          else ...[
            for (final task in tasks)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Expanded(
                          child: Text(
                            _label(l10n, task.task),
                            style: TokenText.body,
                          ),
                        ),
                        Text('A\$${_aud(task.costAud)}', style: TokenText.body),
                      ],
                    ),
                    Text(
                      l10n.usageTaskLine(
                        task.calls ?? 0,
                        ((task.averageLatencyMs ?? 0) / 1000).toStringAsFixed(
                          1,
                        ),
                        ((task.escalationRate ?? 0) * 100).round(),
                        task.estimatesReused ?? 0,
                      ),
                      style: TokenText.bodyS.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                  ],
                ),
              ),
            const Divider(),
            Row(
              children: [
                Expanded(child: Text(l10n.usageTotal, style: TokenText.body)),
                Text('A\$${_aud(usage.totalCostAud)}', style: TokenText.body),
              ],
            ),
          ],
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.usageEstimates,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }

  static String _label(AppLocalizations l10n, String? task) => switch (task) {
    'post_log_feedback' => l10n.usageTaskFeedback,
    null => '',
    _ => taskLabel(l10n, task),
  };
}

/// What reusing earlier estimates saved over the period (FR-AI-05, FR-FOOD-09).
class _SavingsCard extends StatelessWidget {
  const _SavingsCard({required this.savings, required this.period});

  final List<CacheSaving> savings;

  /// The period shown, such as "November 2026".
  final String period;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SectionLabel(l10n.usageSavedTitleIn(period)),
          const SizedBox(height: TokenSpace.s8),
          for (final saving in savings)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Expanded(
                        child: Text(switch (saving.task) {
                          'nutritionist' => l10n.usageSavedFood,
                          'session_burn' => l10n.usageSavedBurns,
                          final task => taskLabel(l10n, task ?? ''),
                        }, style: TokenText.body),
                      ),
                      Text(
                        l10n.usageSavedAud(_aud(saving.savedAud)),
                        style: TokenText.body,
                      ),
                    ],
                  ),
                  Text(
                    l10n.usageSavedLine(
                      saving.hits ?? 0,
                      saving.misses ?? 0,
                      ((saving.hitRate ?? 0) * 100).round(),
                      _tokens(saving.tokensSaved ?? 0),
                    ),
                    style: TokenText.bodyS.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                ],
              ),
            ),
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.usageSavedNote,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }
}

/// Calls on the person's own AI, apart from Relentless's (FR-OWN-09): by
/// provider and model, in tokens. No cost: prices are the provider's.
class _OwnAiCard extends StatelessWidget {
  const _OwnAiCard({required this.used, required this.period});

  final List<OwnAiSpend> used;

  /// The period shown, such as "November 2026".
  final String period;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SectionLabel(l10n.usageOwnAiTitleIn(period)),
          const SizedBox(height: TokenSpace.s8),
          for (final row in used)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Expanded(
                        child: Text(
                          (row.model ?? '').isEmpty
                              ? row.providerLabel ?? row.provider ?? ''
                              : '${row.providerLabel ?? row.provider} · ${row.model}',
                          style: TokenText.body,
                        ),
                      ),
                      Text(
                        l10n.usageOwnAiCalls(row.calls ?? 0),
                        style: TokenText.body,
                      ),
                    ],
                  ),
                  Text(
                    l10n.usageOwnAiTokens(
                      _tokens(row.inputTokens ?? 0),
                      _tokens(row.outputTokens ?? 0),
                    ),
                    style: TokenText.bodyS.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                ],
              ),
            ),
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.usageOwnAiNote,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }
}

/// Every month with AI use, newest first, and all of it together (FR-AI-05).
/// Tapping a month shows it below.
class _HistoryCard extends StatelessWidget {
  const _HistoryCard({
    required this.months,
    required this.selected,
    required this.onSelected,
  });

  final List<UsageMonth> months;

  /// The period shown below: a yyyy-MM month or [usageAllTime].
  final String selected;

  final ValueChanged<String> onSelected;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    num cost = 0;
    num saved = 0;
    var calls = 0;
    for (final month in months) {
      cost += month.costAud ?? 0;
      saved += month.savedAud ?? 0;
      calls += month.calls ?? 0;
    }
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SectionLabel(l10n.usageHistoryTitle),
          const SizedBox(height: TokenSpace.s4),
          for (final month in months)
            _HistoryRow(
              label: _monthName(month.month ?? ''),
              costAud: month.costAud,
              line: l10n.usageHistoryLine(
                month.calls ?? 0,
                _aud(month.savedAud),
              ),
              selected: month.month == selected,
              onTap: () => onSelected(month.month ?? ''),
            ),
          const Divider(),
          _HistoryRow(
            label: l10n.usageAllTime,
            costAud: cost,
            line: l10n.usageHistoryLine(calls, _aud(saved)),
            selected: selected == usageAllTime,
            onTap: () => onSelected(usageAllTime),
          ),
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.usageHistoryNote,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }
}

class _HistoryRow extends StatelessWidget {
  const _HistoryRow({
    required this.label,
    required this.costAud,
    required this.line,
    required this.selected,
    required this.onTap,
  });

  final String label;
  final num? costAud;
  final String line;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final colour = selected ? TokenColors.accentBlue : null;
    return Semantics(
      button: true,
      selected: selected,
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(TokenRadius.chip),
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Expanded(
                    child: Text(
                      label,
                      style: TokenText.body.copyWith(color: colour),
                    ),
                  ),
                  Text(
                    'A\$${_aud(costAud)}',
                    style: TokenText.body.copyWith(color: colour),
                  ),
                ],
              ),
              Text(
                line,
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Tokens in thousands once there are a thousand or more: 290k.
String _tokens(int tokens) =>
    tokens < 1000 ? '$tokens' : '${(tokens / 1000).round()}k';

String _aud(num? value) => (value ?? 0).toStringAsFixed(2);

String _plain(num value) =>
    value == value.roundToDouble() ? value.toInt().toString() : '$value';
