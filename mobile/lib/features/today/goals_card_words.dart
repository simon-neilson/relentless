part of 'goals_card.dart';

// Goals card: a goal's status, progress and figures, in words.

/// Done or on track.
bool goalIsGood(GoalProgressStatus? status) =>
    status == GoalProgressStatus.done || status == GoalProgressStatus.onTrack;

/// A status's colour (DESIGN.md §2): good when on track, running from
/// behind's amber to off track's red by how far off it is, muted otherwise.
Color goalStatusColour(GoalProgressStatus? status, num? severity) =>
    switch (status) {
      GoalProgressStatus.done ||
      GoalProgressStatus.onTrack => TokenColors.statusGood,
      GoalProgressStatus.behind || GoalProgressStatus.offTrack => Color.lerp(
        TokenColors.statusBehind,
        TokenColors.statusError,
        (severity ?? 0).toDouble().clamp(0, 1),
      )!,
      _ => TokenColors.textMuted,
    };

/// A goal's status in a word. A goal waiting for its metric's first data
/// says so rather than No data (FR-MET-07), and one judged on the day's
/// deficit while weigh-ins are few says so too (FR-GOAL-04, D75).
String goalStatusLabel(
  AppLocalizations l10n,
  GoalProgressStatus? status, {
  GoalProgressSource? source,
  bool onDeficit = false,
  String? toGo,
}) => source?.hold == GoalProgressSourceHold.waitingForData
    ? l10n.goalStatusWaiting
    : onDeficit
    ? l10n.goalStatusOnDeficit(goalStatusLabel(l10n, status, toGo: toGo))
    : switch (status) {
        GoalProgressStatus.toGo when toGo != null => l10n.goalStatusAmountToGo(
          toGo,
        ),
        GoalProgressStatus.done => l10n.goalStatusDone,
        GoalProgressStatus.onTrack => l10n.goalStatusOnTrack,
        GoalProgressStatus.behind => l10n.goalStatusBehind,
        GoalProgressStatus.offTrack => l10n.goalStatusOffTrack,
        GoalProgressStatus.toGo => l10n.goalStatusToGo,
        GoalProgressStatus.tooEarly => l10n.goalStatusTooEarly,
        GoalProgressStatus.paused => l10n.goalStatusPaused,
        GoalProgressStatus.noData || null => l10n.goalStatusNoData,
      };

/// A goal's status in words, as [goalStatusLabel], with how much is left
/// while its day or week is open: "1 to go", "41 g to go".
String goalProgressLabel(AppLocalizations l10n, GoalProgress goal) =>
    goalStatusLabel(
      l10n,
      goal.status,
      source: goal.source,
      onDeficit: goal.onDeficit ?? false,
      toGo: goalToGo(goal),
    );

/// How much a goal still needs while its period is open, in words: a count
/// of sessions, times, days or workouts on its own ("1"), any other measure
/// with its unit ("41 g"). Null when the goal isn't [GoalProgressStatus.toGo]
/// or nothing is left.
String? goalToGo(GoalProgress goal) {
  final target = goal.target?.toDouble();
  if (goal.status != GoalProgressStatus.toGo || target == null) return null;
  final left = target - (goal.value?.toDouble() ?? 0);
  final unit = goal.unit ?? '';
  final amount = goalAmount(left, unit);
  if (left <= 0 || amount == '0') return null;
  const counts = {'sessions', 'times', 'days', 'workouts'};
  return unit.isEmpty || counts.contains(unit) ? amount : '$amount $unit';
}

/// A goal's figure: whole numbers for counts and grams, one decimal place
/// for kg, cm and the rest.
String goalAmount(num? value, String unit) =>
    const {
      'sessions',
      'times',
      'days',
      'g',
      'kcal',
      'steps',
      'workouts',
      'min',
    }.contains(unit)
    ? StatsFormat.whole(value)
    : StatsFormat.oneDp(value);

/// A goal's unit for [amount]: a counted unit is singular for exactly one,
/// "1 session", and every other unit stays as the goal has it.
String goalUnit(num? amount, String unit) {
  const singular = {
    'sessions': 'session',
    'times': 'time',
    'days': 'day',
    'steps': 'step',
    'workouts': 'workout',
  };
  // These units are shown in whole numbers, so one is whatever rounds to 1.
  final one = amount != null && amount.round() == 1;
  return one ? singular[unit] ?? unit : unit;
}

/// The line under a goal's name: its figure for the period, in words.
String goalFigure(AppLocalizations l10n, GoalProgress goal) {
  if (goal.kind == GoalProgressKind.habit) return _habitFigure(l10n, goal);
  final held = _heldFigure(l10n, goal);
  if (held != null) return held;
  if (goal.status == GoalProgressStatus.paused) return l10n.goalFigurePaused;
  final metric = goal.metric;
  if (metric == null) return l10n.goalFigureNotMeasured;
  final value = goal.value;
  if (value == null) return _noValueFigure(l10n, metric);
  return _valueFigure(l10n, goal, metric, value);
}

String _habitFigure(AppLocalizations l10n, GoalProgress goal) {
  if (goal.cadence == GoalProgressCadence.weekly) {
    final target = goalAmount(goal.target, goal.unit ?? '');
    return l10n.goalHabitWeek((goal.value ?? 0).round(), target);
  }
  if (goal.ticked ?? false) return l10n.goalHabitTicked(goal.streak ?? 1);
  return goal.status == GoalProgressStatus.offTrack
      ? l10n.goalHabitMissed
      : l10n.goalHabitNotYet;
}

/// A goal held by its metric's source (FR-MET-07), or null.
String? _heldFigure(AppLocalizations l10n, GoalProgress goal) {
  if (goal.source case GoalProgressSource(:final hold?, metric: final view?)) {
    if (hold == GoalProgressSourceHold.waitingForData) {
      return l10n.goalFigureWaiting(metricNoSourceLine(l10n, view));
    }
    if (hold == GoalProgressSourceHold.paused) {
      return l10n.goalFigureSourcePaused(view.label ?? view.metric ?? '');
    }
  }
  return null;
}

/// A level read from a trend has no data without a reading in its period.
String _noValueFigure(AppLocalizations l10n, String metric) {
  if (metric == 'weight.trend') return l10n.goalFigureNoWeighIn;
  return metric.endsWith('.trend')
      ? l10n.goalFigureNoReading
      : l10n.goalFigureNoData;
}

String _valueFigure(
  AppLocalizations l10n,
  GoalProgress goal,
  String metric,
  num value,
) {
  final unit = goal.unit ?? '';
  final target = goalAmount(goal.target, unit);
  final shown = goalAmount(value, unit);
  if (goal.cadence == GoalProgressCadence.ongoing &&
      goal.status == GoalProgressStatus.tooEarly) {
    return metric == 'weight.trend'
        ? l10n.goalFigureFewWeighIns(shown, unit)
        : l10n.goalFigureFewReadings(shown, unit);
  }
  return switch (goal.cadence) {
    GoalProgressCadence.weekly => l10n.goalFigureWeek(shown, target, unit),
    GoalProgressCadence.monthly => l10n.goalFigureMonth(shown, target, unit),
    GoalProgressCadence.byDate => l10n.goalFigureByDate(
      shown,
      unit,
      StatsFormat.percent((goal.progress ?? 0).clamp(0, 1)),
    ),
    GoalProgressCadence.ongoing => l10n.goalFigureOngoing(shown, unit),
    _ => l10n.goalFigureDay(shown, target, unit),
  };
}

/// Where a by-date goal's pace line is today, as a share of the way from the
/// start to the target; null for any other goal.
double? paceShare(GoalProgress goal) {
  final start = goal.start;
  final expected = goal.expected;
  final target = goal.target;
  if (goal.cadence != GoalProgressCadence.byDate ||
      start == null ||
      expected == null ||
      target == null ||
      target == start) {
    return null;
  }
  return ((expected - start) / (target - start)).toDouble().clamp(0, 1);
}
