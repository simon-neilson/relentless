import 'package:flutter_riverpod/flutter_riverpod.dart';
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

/// A month of AI use: the yyyy-MM month, or null for this one.
final usageProvider = FutureProvider.autoDispose.family<UsageResponse, String?>(
  (ref, month) => ref.watch(apiProvider).usage.getUsage(month: month),
  retry: (_, _) => null,
);

/// What the AI costs, by task (FR-AI-05), and the monthly budget (FR-SET-04).
class UsageScreen extends ConsumerStatefulWidget {
  const UsageScreen({super.key});

  @override
  ConsumerState<UsageScreen> createState() => _UsageScreenState();
}

class _UsageScreenState extends ConsumerState<UsageScreen> {
  bool _lastMonth = false;

  String? get _month {
    if (!_lastMonth) return null;
    final now = DateTime.now();
    final last = DateTime(now.year, now.month - 1);
    return '${last.year}-${last.month.toString().padLeft(2, '0')}';
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final usage = ref.watch(usageProvider(_month));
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
                SegmentedButton<bool>(
                  segments: [
                    ButtonSegment(
                      value: false,
                      label: Text(l10n.usageThisMonth),
                    ),
                    ButtonSegment(
                      value: true,
                      label: Text(l10n.usageLastMonth),
                    ),
                  ],
                  selected: {_lastMonth},
                  onSelectionChanged: (choice) =>
                      setState(() => _lastMonth = choice.first),
                ),
                const SizedBox(height: TokenLayout.cardGap),
                _TasksCard(usage: value),
                if (value.cache?.isNotEmpty ?? false) ...[
                  const SizedBox(height: TokenLayout.cardGap),
                  _SavingsCard(savings: value.cache!),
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
  const _TasksCard({required this.usage});

  final UsageResponse usage;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final tasks = usage.tasks ?? const <TaskSpend>[];
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SectionLabel(l10n.usageByTask),
          const SizedBox(height: TokenSpace.s8),
          if (tasks.isEmpty)
            Text(
              l10n.usageNone,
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

/// What reusing earlier estimates saved this month (FR-AI-05, FR-FOOD-09).
class _SavingsCard extends StatelessWidget {
  const _SavingsCard({required this.savings});

  final List<CacheSaving> savings;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SectionLabel(l10n.usageSavedTitle),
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

/// Tokens in thousands once there are a thousand or more: 290k.
String _tokens(int tokens) =>
    tokens < 1000 ? '$tokens' : '${(tokens / 1000).round()}k';

String _aud(num? value) => (value ?? 0).toStringAsFixed(2);

String _plain(num value) =>
    value == value.roundToDouble() ? value.toInt().toString() : '$value';
