part of 'goals_card.dart';

// Goals card: a goal's detail, opened from its row, and its history.

/// How a goal is going, opened from its row: the goal in words, when it
/// started and the pace, what's still needed, the last periods, and Trends.
class GoalDetail extends StatelessWidget {
  const GoalDetail({super.key, required this.goal});

  final GoalProgress goal;

  static final _day = DateFormat('d MMM');

  static String _date(String? text) =>
      text == null ? StatsFormat.missing : _day.format(ApiDate.parse(text));

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final history = goal.history ?? const <GoalProgressHistoryItem>[];
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        for (final (label, value) in rows(l10n, goal))
          Padding(
            padding: const EdgeInsets.only(bottom: TokenSpace.s4),
            child: Row(
              children: [
                Text(
                  label,
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
                const Spacer(),
                Text(value, style: TokenText.bodyS),
              ],
            ),
          ),
        if (_ongoingLevel(goal) && !goalIsGood(goal.status))
          Padding(
            padding: const EdgeInsets.only(bottom: TokenSpace.s4),
            child: Text(
              l10n.goalNoDateHint,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ),
        if (goal.milestones != null)
          Padding(
            padding: const EdgeInsets.only(top: TokenSpace.s4),
            child: MilestoneDetail(goal: goal),
          )
        else if (history.isNotEmpty)
          Padding(
            padding: const EdgeInsets.only(top: TokenSpace.s4),
            child: _GoalHistory(goal: goal, history: history),
          ),
        if (goal.actions?.isNotEmpty ?? false) GoalActions(goal: goal),
        _links(context, l10n),
      ],
    );
  }

  Widget _links(BuildContext context, AppLocalizations l10n) => Wrap(
    spacing: TokenSpace.s8,
    children: [
      if (goal.milestones != null || (goal.canBreakDown ?? false))
        Consumer(
          builder: (context, ref, _) => TextButton(
            key: const ValueKey('goalMilestones'),
            onPressed: () => openMilestones(context, ref, goal),
            child: Text(
              goal.milestones != null
                  ? l10n.milestoneChange
                  : l10n.milestoneBreakDown,
            ),
          ),
        ),
      if (goal.sectionId case final section?)
        TextButton(
          key: const ValueKey('editGoal'),
          onPressed: () => context.push(AppRoutes.coachSection(section)),
          child: Text(l10n.goalEdit),
        ),
      if (goal.metric case final metric?)
        TextButton(
          onPressed: () => context.push(AppRoutes.trendsMetric(metric)),
          child: Text(l10n.goalSeeTrends),
        ),
    ],
  );

  /// An ongoing goal for a measurement, judged by which way it's heading.
  static bool _ongoingLevel(GoalProgress goal) =>
      goal.cadence == GoalProgressCadence.ongoing &&
      goal.kind == GoalProgressKind.measured &&
      (goal.start != null || goal.recentChange != null);

  /// The detail's lines, label and value: the goal in words, then what its
  /// cadence says about how it's going.
  static List<(String, String)> rows(
    AppLocalizations l10n,
    GoalProgress goal,
  ) => [
    ?_targetRow(l10n, goal),
    ...MilestoneDetail.rows(l10n, goal),
    ...switch (goal.cadence) {
      GoalProgressCadence.byDate => _byDateRows(l10n, goal),
      _ when _ongoingLevel(goal) => _ongoingRows(l10n, goal),
      GoalProgressCadence.weekly ||
      GoalProgressCadence.monthly => _weeklyRows(l10n, goal),
      _ => const <(String, String)>[],
    },
    if (goal.judgedTo != null) (l10n.goalJudgedTo, _date(goal.judgedTo)),
    // A goal made of several, such as a budget's limits (FR-MON-11).
    for (final part in goal.parts ?? const <GoalPart>[])
      (
        part.name ?? '',
        [
          '${goalAmount(part.value, goal.unit ?? '')} '
              '${l10n.goalFigureOf(_amount(goal, part.target))}',
          goalStatusLabel(
            l10n,
            part.status == null
                ? null
                : GoalProgressStatus.fromJson(part.status!.value),
          ),
        ].join(' · '),
      ),
  ];

  /// The goal in words, less its name, which the row already shows.
  static (String, String)? _targetRow(
    AppLocalizations l10n,
    GoalProgress goal,
  ) {
    final summary = goal.summary;
    if (summary == null || summary.isEmpty) return null;
    final prefix = '${goal.name}: ';
    final aim = summary.startsWith(prefix)
        ? summary.substring(prefix.length)
        : summary;
    return (
      l10n.goalTarget,
      [aim, if (goal.due != null) l10n.goalDue(_date(goal.due))].join(' · '),
    );
  }

  static String _amount(GoalProgress goal, num? v) {
    final unit = goal.unit ?? '';
    return '${goalAmount(v, unit)} $unit'.trim();
  }

  /// By a date: where it started, the pace line today, and what's needed.
  static List<(String, String)> _byDateRows(
    AppLocalizations l10n,
    GoalProgress goal,
  ) {
    final unit = goal.unit ?? '';
    return [
      (
        l10n.goalStarted,
        '${_date(goal.startedOn)} · ${_amount(goal, goal.start)}',
      ),
      if (goal.expected case final expected?)
        (l10n.goalPaceToday, _pace(l10n, goal, expected)),
      if (goal.neededPerWeek case final needed?)
        (
          l10n.goalNeeded,
          l10n.goalPerWeek('${StatsFormat.change(needed)} $unit'.trim()),
        ),
    ];
  }

  /// The pace line today, and how far ahead or behind it the goal is.
  static String _pace(AppLocalizations l10n, GoalProgress goal, num expected) {
    final pace = _amount(goal, expected);
    final value = goal.value;
    if (value == null) return pace;
    final losing = (goal.target ?? 0) < (goal.start ?? 0);
    final gap = value - expected;
    if (gap == 0) return pace;
    final ahead = losing ? gap < 0 : gap > 0;
    final by = _amount(goal, gap.abs());
    return '$pace · ${ahead ? l10n.goalAhead(by) : l10n.goalBehindBy(by)}';
  }

  /// Ongoing: where it started, and the last two weeks' change.
  static List<(String, String)> _ongoingRows(
    AppLocalizations l10n,
    GoalProgress goal,
  ) => [
    if (goal.start != null)
      (
        l10n.goalStarted,
        '${_date(goal.startedOn)} · ${_amount(goal, goal.start)}',
      ),
    if (goal.recentChange case final change?)
      (
        l10n.goalLastTwoWeeks,
        '${StatsFormat.change(change)} ${goal.unit ?? ''}'.trim(),
      ),
  ];

  /// Weekly: the period, and for a measurement the pace so far.
  static List<(String, String)> _weeklyRows(
    AppLocalizations l10n,
    GoalProgress goal,
  ) => [
    (l10n.goalPeriod, '${_date(goal.periodFrom)} – ${_date(goal.periodTo)}'),
    if (goal.expected case final expected?
        when goal.kind != GoalProgressKind.habit)
      (l10n.goalPace, _amount(goal, expected)),
  ];
}

/// The last periods as dots, said aloud as how many were on track.
class _GoalHistory extends StatelessWidget {
  const _GoalHistory({required this.goal, required this.history});

  final GoalProgress goal;
  final List<GoalProgressHistoryItem> history;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final done = history
        .where(
          (s) =>
              s == GoalProgressHistoryItem.done ||
              s == GoalProgressHistoryItem.onTrack,
        )
        .length;
    return Semantics(
      label: l10n.goalHistoryA11y(done, history.length),
      excludeSemantics: true,
      child: Row(
        children: [
          Text(
            goal.cadence == GoalProgressCadence.daily
                ? l10n.goalLastDays(history.length)
                : l10n.goalLastWeeks(history.length),
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
          const Spacer(),
          for (final status in history) ...[
            const SizedBox(width: TokenSpace.s4),
            Container(
              width: 10,
              height: 10,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: goalStatusColour(
                  GoalProgressStatus.fromJson(status.value),
                  status == GoalProgressHistoryItem.behind ? 0 : 1,
                ),
              ),
            ),
          ],
        ],
      ),
    );
  }
}
