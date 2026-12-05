part of 'milestones.dart';

// Milestones: the sheet that sets them out, and the choice it opens with.

/// Opens the milestones sheet for a goal, and saves or removes what's chosen,
/// with Undo.
Future<void> openMilestones(
  BuildContext context,
  WidgetRef ref,
  GoalProgress goal,
) async {
  final l10n = AppLocalizations.of(context);
  final messenger = ScaffoldMessenger.of(context);
  final id = goal.id;
  if (id == null) return;
  final before = goal.milestones?.items
      ?.where((m) => !(m.last ?? false))
      .map((m) => MilestoneInput(value: m.value ?? 0, due: m.due ?? ''))
      .toList();
  final choice = await showAppSheet<_Choice>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    builder: (_) => MilestonesSheet(goal: goal),
  );
  if (choice == null) return;
  final goals = ref.read(apiProvider).goals;
  Future<void> restore() async {
    if (before == null || before.isEmpty) {
      await goals.deleteGoalsByIdMilestones(id: id);
    } else {
      await goals.putGoalsByIdMilestones(
        id: id,
        body: SaveMilestonesRequest(milestones: before),
      );
    }
    ref.read(goalsChangedProvider.notifier).changed();
  }

  try {
    if (choice.remove) {
      await goals.deleteGoalsByIdMilestones(id: id);
    } else {
      await goals.putGoalsByIdMilestones(
        id: id,
        body: SaveMilestonesRequest(
          milestones: choice.milestones,
          due: choice.due,
        ),
      );
    }
    unawaited(HapticFeedback.lightImpact());
    ref.read(goalsChangedProvider.notifier).changed();
    messenger.showSnackBar(
      SnackBar(
        content: Text(
          choice.remove ? l10n.milestoneRemoved : l10n.milestoneSaved,
        ),
        action: SnackBarAction(
          label: l10n.logUndo,
          onPressed: () => unawaited(restore()),
        ),
      ),
    );
  } on Object catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
  }
}

/// What the sheet hands back: milestones to save, or remove them all.
class _Choice {
  const _Choice.save(this.milestones, this.due) : remove = false;
  const _Choice.remove() : milestones = const [], due = null, remove = true;

  final List<MilestoneInput> milestones;
  final String? due;
  final bool remove;
}

/// Plans a goal's milestones (FR-GOAL-18): for an ongoing goal, a date from
/// paces first; then how often, the milestones to change, and Save.
class MilestonesSheet extends ConsumerStatefulWidget {
  const MilestonesSheet({super.key, required this.goal});

  final GoalProgress goal;

  @override
  ConsumerState<MilestonesSheet> createState() => _MilestonesSheetState();
}

class _MilestonesSheetState extends ConsumerState<MilestonesSheet> {
  int _every = 4;
  String? _due;
  MilestonePlan? _plan;
  List<MilestoneInput> _milestones = const [];
  bool _loading = true;
  bool _failed = false;

  @override
  void initState() {
    super.initState();
    _due = widget.goal.due;
    final saved = widget.goal.milestones?.items;
    if (saved != null && saved.isNotEmpty) {
      // Start from the saved milestones, the goal itself last.
      _milestones = [
        for (final m in saved)
          if (m.state != GoalMilestoneState.reached &&
              m.state != GoalMilestoneState.passed)
            MilestoneInput(value: m.value ?? 0, due: m.due ?? ''),
      ];
      _keptBefore = [
        for (final m in saved)
          if (!(m.last ?? false) &&
              (m.state == GoalMilestoneState.reached ||
                  m.state == GoalMilestoneState.passed))
            MilestoneInput(value: m.value ?? 0, due: m.due ?? ''),
      ];
      _loading = false;
      unawaited(_load(quiet: true));
    } else {
      unawaited(_load());
    }
  }

  /// Reached and passed-by milestones, which stay as they were (FR-GOAL-23).
  List<MilestoneInput> _keptBefore = const [];

  Future<void> _load({bool quiet = false}) async {
    if (!quiet) setState(() => _loading = true);
    try {
      final plan = await ref
          .read(apiProvider)
          .goals
          .postGoalsMilestonesPlan(
            body: MilestonePlanRequest(
              goalId: widget.goal.id,
              due: _due,
              everyWeeks: _every,
            ),
          );
      if (!mounted) return;
      setState(() {
        _plan = plan;
        if (!quiet) _milestones = plan.milestones ?? const [];
        _loading = false;
        _failed = false;
      });
    } on Object {
      if (!mounted) return;
      setState(() {
        _loading = false;
        _failed = !quiet;
      });
    }
  }

  Future<void> _edit(int index) async {
    final l10n = AppLocalizations.of(context);
    final m = _milestones[index];
    final unit = widget.goal.unit ?? '';
    final value = TextEditingController(text: goalAmount(m.value, unit));
    var due = ApiDate.parse(m.due);
    final changed = await showDialog<MilestoneInput>(
      context: context,
      builder: (context) => StatefulBuilder(
        builder: (context, setDialog) => AlertDialog(
          title: Text(l10n.milestoneEditTitle(_keptBefore.length + index + 1)),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              TextField(
                key: const ValueKey('milestoneValueField'),
                controller: value,
                keyboardType: const TextInputType.numberWithOptions(
                  decimal: true,
                ),
                decoration: InputDecoration(
                  labelText: l10n.milestoneEditValue(unit),
                ),
              ),
              const SizedBox(height: TokenSpace.s12),
              Row(
                children: [
                  Text(
                    l10n.milestoneEditDate,
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                  const Spacer(),
                  TextButton(
                    onPressed: () async {
                      final picked = await showDatePicker(
                        context: context,
                        initialDate: due,
                        firstDate: DateTime.now(),
                        lastDate: DateTime.now().add(const Duration(days: 800)),
                      );
                      if (picked != null) setDialog(() => due = picked);
                    },
                    child: Text(_day.format(due)),
                  ),
                ],
              ),
            ],
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(context),
              child: Text(l10n.cancel),
            ),
            TextButton(
              onPressed: () {
                final v = num.tryParse(value.text.replaceAll(',', '.'));
                if (v == null) return;
                Navigator.pop(
                  context,
                  MilestoneInput(value: v, due: ApiDate.of(due)),
                );
              },
              child: Text(l10n.milestoneEditDone),
            ),
          ],
        ),
      ),
    );
    value.dispose();
    if (changed == null || !mounted) return;
    setState(() {
      _milestones = [..._milestones]..[index] = changed;
    });
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final goal = widget.goal;
    final unit = goal.unit ?? '';
    final plan = _plan;
    final needsDate = _due == null;
    final hasSaved = goal.milestones != null;
    // The goal itself is the last; only the ones before it are saved.
    final open = _milestones.where((m) => m.due != _due).toList();
    final canSave = !needsDate && open.isNotEmpty && !_loading;

    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ).clearSystemBar(context),
      children: [
        Text(l10n.milestoneSheetTitle, style: TokenText.title),
        const SizedBox(height: TokenSpace.s4),
        Text(goal.name ?? '', style: TokenText.bodyS),
        const SizedBox(height: TokenSpace.s8),
        Text(
          l10n.milestoneSheetBody,
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
        const SizedBox(height: TokenSpace.s16),
        ..._body(l10n, plan, unit, hasSaved: hasSaved),
        const SizedBox(height: TokenSpace.s16),
        GradientButton(
          key: const ValueKey('saveMilestones'),
          label: l10n.milestoneSave,
          onPressed: canSave
              ? () => Navigator.pop(
                  context,
                  _Choice.save([..._keptBefore, ...open], _due),
                )
              : null,
        ),
        if (hasSaved)
          TextButton(
            key: const ValueKey('removeMilestones'),
            onPressed: () => Navigator.pop(context, const _Choice.remove()),
            child: Text(l10n.milestoneRemove),
          ),
      ],
    );
  }

  /// What the sheet holds between its heading and its buttons: the paces to
  /// choose a date from, or the plan.
  List<Widget> _body(
    AppLocalizations l10n,
    MilestonePlan? plan,
    String unit, {
    required bool hasSaved,
  }) {
    if (_loading) return const [Center(child: CircularProgressIndicator())];
    if (_failed) {
      return [Text(l10n.milestoneLoadFailed, style: TokenText.bodyS)];
    }
    if (plan?.problem case final problem? when !hasSaved) {
      return [Text(problem, style: TokenText.bodyS)];
    }
    if (_due == null) return _paces(l10n, plan, unit);
    return _planned(l10n, plan, unit);
  }

  List<Widget> _paces(
    AppLocalizations l10n,
    MilestonePlan? plan,
    String unit,
  ) => [
    Text(l10n.milestoneByWhen, style: TokenText.bodyS),
    const SizedBox(height: TokenSpace.s4),
    Text(
      l10n.milestoneByWhenBody,
      style: TokenText.caption.copyWith(color: TokenColors.textMuted),
    ),
    const SizedBox(height: TokenSpace.s8),
    for (final pace in plan?.paces ?? const <MilestonePace>[])
      ListTile(
        key: ValueKey('milestonePace${pace.due}'),
        contentPadding: EdgeInsets.zero,
        title: Text(
          l10n.milestonePace(
            '${StatsFormat.change(pace.perWeek ?? 0)} $unit'.trim(),
            _date(pace.due),
          ),
          style: TokenText.bodyS,
        ),
        subtitle: pace.own ?? false
            ? Text(
                l10n.milestoneYourPace,
                style: TokenText.caption.copyWith(
                  color: TokenColors.statusGood,
                ),
              )
            : null,
        onTap: () {
          setState(() => _due = pace.due);
          unawaited(_load());
        },
      ),
  ];

  List<Widget> _planned(
    AppLocalizations l10n,
    MilestonePlan? plan,
    String unit,
  ) => [
    Text(
      l10n.milestoneEvery,
      style: TokenText.caption.copyWith(color: TokenColors.textMuted),
    ),
    const SizedBox(height: TokenSpace.s8),
    Segmented<int>(
      segments: [
        for (final w in const [2, 4, 6]) (w, l10n.milestoneEveryWeeks(w)),
      ],
      selected: _every,
      semanticLabel: l10n.milestoneEvery,
      onSelected: (w) {
        setState(() => _every = w);
        unawaited(_load());
      },
    ),
    const SizedBox(height: TokenSpace.s12),
    if (plan?.start case final start?)
      Text(
        l10n.milestoneStartsFrom(_amount(start, unit)),
        style: TokenText.caption.copyWith(color: TokenColors.textMuted),
      ),
    const SizedBox(height: TokenSpace.s8),
    for (final (i, m) in _milestones.indexed) _planRow(l10n, i, m, unit),
  ];

  Widget _planRow(
    AppLocalizations l10n,
    int i,
    MilestoneInput m,
    String unit,
  ) => ListTile(
    key: ValueKey('milestonePlan$i'),
    contentPadding: EdgeInsets.zero,
    dense: true,
    leading: Text(
      '${_keptBefore.length + i + 1}',
      style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
    ),
    title: Text(
      l10n.milestoneNextValue(_amount(m.value, unit), _date(m.due)),
      style: TokenText.bodyS,
    ),
    trailing: m.due == _due
        ? Text(
            l10n.milestoneTheGoal,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          )
        : null,
    onTap: m.due == _due ? null : () => _edit(i),
  );
}
