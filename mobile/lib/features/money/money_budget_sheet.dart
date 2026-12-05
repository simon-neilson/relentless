import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/gradient_button.dart';
import '../coach/context_sections.dart';
import '../setup/setup_coach_screen.dart' show goalsSectionType;
import 'money_data.dart';

/// What the budget sheet did.
enum MoneyBudgetOutcome { saved, removed }

/// Making or changing a budget (FR-MON-11): one goal, each money month, at
/// most the sum of its limits. Each limit is on a spending category, or on
/// everything else. The sheet saves it, and closes with what it did.
class MoneyBudgetSheet extends ConsumerStatefulWidget {
  const MoneyBudgetSheet({super.key, this.budget});

  /// The budget to change, or null to make one.
  final MoneyBudgetView? budget;

  @override
  ConsumerState<MoneyBudgetSheet> createState() => _MoneyBudgetSheetState();
}

/// A limit's choice that stands for everything else (a null category).
const _everything = '*';

class _Line {
  _Line({this.category, String amount = ''})
    : amount = TextEditingController(text: amount);

  /// A category id, [_everything], or null until one is chosen.
  String? category;
  final TextEditingController amount;
}

class _MoneyBudgetSheetState extends ConsumerState<MoneyBudgetSheet> {
  late final _name = TextEditingController();
  late final List<_Line> _lines = [
    for (final l in widget.budget?.limits ?? const <MoneyBudgetLimitView>[])
      _Line(
        category: l.categoryId ?? _everything,
        amount: _typed(l.limitCents ?? 0),
      ),
    if (widget.budget == null) _Line(),
  ];
  String? _error;
  bool _saving = false;

  static String _typed(int cents) =>
      cents % 100 == 0 ? '${cents ~/ 100}' : (cents / 100).toStringAsFixed(2);

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_name.text.isEmpty && widget.budget == null) {
      _name.text = AppLocalizations.of(context).moneyBudgetDefaultName;
    }
  }

  @override
  void dispose() {
    _name.dispose();
    for (final line in _lines) {
      line.amount.dispose();
    }
    super.dispose();
  }

  int get _total =>
      _lines.fold(0, (sum, line) => sum + (moneyCents(line.amount.text) ?? 0));

  Future<void> _save() async {
    final l10n = AppLocalizations.of(context);
    final limits = <MoneyBudgetLimitView>[];
    for (final line in _lines) {
      final cents = moneyCents(line.amount.text);
      final category = line.category;
      if (category == null || cents == null) {
        setState(() => _error = l10n.moneyBudgetNeeds);
        return;
      }
      limits.add(
        MoneyBudgetLimitView(
          categoryId: category == _everything ? null : category,
          limitCents: cents,
        ),
      );
    }
    if (limits.isEmpty) {
      setState(() => _error = l10n.moneyBudgetNeeds);
      return;
    }
    final api = ref.read(apiProvider).money;
    final budget = widget.budget;
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      if (budget != null) {
        await api.putMoneyBudgetsByIdLimits(
          id: budget.id!,
          body: MoneyBudgetLimitsRequest(limits: limits),
        );
      } else {
        final sections = await ref.read(contextSectionsProvider.future);
        final goals = sections
            .where((s) => s.type == goalsSectionType)
            .firstOrNull;
        if (goals?.id == null) {
          setState(() => _error = l10n.moneyBudgetNoGoals);
          return;
        }
        await api.postMoneyBudgets(
          body: MoneyBudgetRequest(
            sectionId: goals!.id!,
            name: _name.text.trim().isEmpty
                ? l10n.moneyBudgetDefaultName
                : _name.text.trim(),
            cadence: MoneyBudgetRequestCadence.monthly,
            limits: limits,
          ),
        );
      }
      if (mounted) Navigator.of(context).pop(MoneyBudgetOutcome.saved);
    } on Object catch (error) {
      if (mounted) {
        setState(() => _error = ApiProblem.from(error).message(l10n));
      }
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Future<void> _remove() async {
    final l10n = AppLocalizations.of(context);
    final sure = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.moneyBudgetDeleteTitle),
        content: Text(l10n.moneyBudgetDeleteBody),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: Text(l10n.moneyBudgetDeleteCancel),
          ),
          TextButton(
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(l10n.moneyBudgetDelete),
          ),
        ],
      ),
    );
    if (sure != true || !mounted) return;
    setState(() => _saving = true);
    try {
      await ref
          .read(apiProvider)
          .money
          .deleteMoneyBudgetsById(id: widget.budget!.id!);
      if (mounted) Navigator.of(context).pop(MoneyBudgetOutcome.removed);
    } on Object catch (error) {
      if (mounted) {
        setState(() => _error = ApiProblem.from(error).message(l10n));
      }
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final categories = [
      for (final c
          in ref.watch(moneyCategoriesProvider).value ??
              const <MoneyCategoryView>[])
        if (c.archived != true && c.kind == 'SPENDING' && c.id != null) c,
    ];
    final editing = widget.budget != null;
    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(
          editing ? l10n.moneyBudgetTitleEdit : l10n.moneyBudgetTitleNew,
          style: TokenText.title,
        ),
        const SizedBox(height: TokenSpace.s8),
        Text(
          l10n.moneyBudgetAbout,
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
        const SizedBox(height: TokenSpace.s16),
        if (!editing) ...[
          TextField(
            controller: _name,
            maxLength: 100,
            decoration: InputDecoration(labelText: l10n.moneyBudgetName),
          ),
          const SizedBox(height: TokenSpace.s4),
        ],
        for (final (i, line) in _lines.indexed) ...[
          if (i > 0) const SizedBox(height: TokenSpace.s12),
          _LineRow(
            key: ObjectKey(line),
            line: line,
            choices: [
              for (final c in categories)
                if (c.id == line.category ||
                    !_lines.any((other) => other.category == c.id))
                  c,
            ],
            everythingFree:
                line.category == _everything ||
                !_lines.any((other) => other.category == _everything),
            onChanged: () => setState(() {}),
            onRemove: _lines.length == 1
                ? null
                : () => setState(() {
                    _lines.remove(line);
                    line.amount.dispose();
                  }),
          ),
        ],
        const SizedBox(height: TokenSpace.s8),
        Align(
          alignment: Alignment.centerLeft,
          child: TextButton.icon(
            onPressed: _lines.length >= 50
                ? null
                : () => setState(() => _lines.add(_Line())),
            icon: const Icon(LucideIcons.plus),
            label: Text(l10n.moneyBudgetAddLimit),
          ),
        ),
        Text(l10n.moneyBudgetTotal(moneyWhole(_total)), style: TokenText.body),
        if (_error != null) ...[
          const SizedBox(height: TokenSpace.s8),
          Text(
            _error!,
            style: TokenText.bodyS.copyWith(color: TokenColors.statusError),
          ),
        ],
        const SizedBox(height: TokenSpace.s16),
        GradientButton(
          label: l10n.moneyBudgetSave,
          onPressed: _saving ? null : _save,
        ),
        if (editing) ...[
          const SizedBox(height: TokenSpace.s8),
          Center(
            child: TextButton(
              onPressed: _saving ? null : _remove,
              child: Text(
                l10n.moneyBudgetDelete,
                style: const TextStyle(color: TokenColors.statusError),
              ),
            ),
          ),
        ],
      ],
    );
  }
}

/// One limit: its category, its amount, and removing it.
class _LineRow extends StatelessWidget {
  const _LineRow({
    super.key,
    required this.line,
    required this.choices,
    required this.everythingFree,
    required this.onChanged,
    required this.onRemove,
  });

  final _Line line;
  final List<MoneyCategoryView> choices;
  final bool everythingFree;
  final VoidCallback onChanged;
  final VoidCallback? onRemove;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Expanded(
          child: DropdownButtonFormField<String>(
            initialValue: line.category,
            isExpanded: true,
            decoration: InputDecoration(labelText: l10n.moneyBudgetCategory),
            items: [
              for (final c in choices)
                DropdownMenuItem(
                  value: c.id,
                  child: Text(c.name ?? '', overflow: TextOverflow.ellipsis),
                ),
              if (everythingFree)
                DropdownMenuItem(
                  value: _everything,
                  child: Text(l10n.moneyBudgetEverythingElse),
                ),
            ],
            onChanged: (value) {
              line.category = value;
              onChanged();
            },
          ),
        ),
        const SizedBox(width: TokenSpace.s8),
        SizedBox(
          width: 112,
          child: TextField(
            controller: line.amount,
            keyboardType: const TextInputType.numberWithOptions(decimal: true),
            decoration: InputDecoration(
              labelText: l10n.moneyBudgetLimit,
              prefixText: r'$',
            ),
            onChanged: (_) => onChanged(),
          ),
        ),
        IconButton(
          visualDensity: VisualDensity.compact,
          tooltip: l10n.moneyBudgetRemoveLimit,
          onPressed: onRemove,
          icon: const Icon(LucideIcons.x),
        ),
      ],
    );
  }
}
