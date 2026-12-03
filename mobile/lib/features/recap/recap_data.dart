import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart' show Color;

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../stats/stats_format.dart';
import '../today/goals_card.dart' show goalAmount;
import '../today/goals_data.dart';

/// A week's story (FR-COACH-11), worked out on the server with no AI. The
/// key is any day in the week, or empty for the last week that has ended.
final weekRecapProvider = FutureProvider.autoDispose.family<WeekRecap, String>((
  ref,
  start,
) {
  ref.watch(goalsChangedProvider);
  final api = ref.watch(apiProvider).yourWeek;
  return api.getRecapWeek(start: start.isEmpty ? null : start);
}, retry: (_, _) => null);

/// Whether Today shows the Your week card now: last week has a story, and
/// it's within the first days of this week (FR-COACH-11). False while it
/// loads or if it can't.
final recapOnTodayProvider = Provider.autoDispose<bool>((ref) {
  final recap = ref.watch(weekRecapProvider('')).value;
  return recap != null && (recap.onToday ?? false) && (recap.hasStory ?? false);
});

/// The weeks with a story, newest first, for Earlier weeks.
final recapWeeksProvider = FutureProvider.autoDispose<List<RecapWeekItem>>((
  ref,
) {
  return ref.watch(apiProvider).yourWeek.getRecapWeeks();
}, retry: (_, _) => null);

final _day = DateFormat('d');
final _dayMonth = DateFormat('d MMM');
final _dueDate = DateFormat('d MMMM');

/// A week's dates, short: "23–29 Nov", or "30 Nov – 6 Dec" across months.
String recapDates(String? start, String? end) {
  final from = DateTime.tryParse(start ?? '');
  final to = DateTime.tryParse(end ?? '');
  if (from == null || to == null) return '';
  return from.month == to.month
      ? '${_day.format(from)}–${_dayMonth.format(to)}'
      : '${_dayMonth.format(from)} – ${_dayMonth.format(to)}';
}

/// A due date as the story says it: "1 June".
String recapDue(String? due) => switch (DateTime.tryParse(due ?? '')) {
  final d? => _dueDate.format(d),
  null => '',
};

/// A length of time: "4 h 30 min", or "45 min".
String recapDuration(AppLocalizations l10n, num? minutes) {
  final total = (minutes ?? 0).round();
  if (total < 60) return l10n.recapMinutes(total);
  return l10n.recapHoursMinutes(total ~/ 60, total % 60);
}

/// A goal's target in words: "8,000 steps or more".
String recapTarget(
  AppLocalizations l10n, {
  required String comparator,
  required num? target,
  required num? targetHigh,
  required String unit,
}) {
  final amount = goalAmount(target, unit);
  return switch (comparator) {
    'AT_LEAST' => l10n.recapTargetAtLeast(amount, unit),
    'AT_MOST' => l10n.recapTargetAtMost(amount, unit),
    'BETWEEN' => l10n.recapTargetBetween(
      amount,
      goalAmount(targetHigh, unit),
      unit,
    ),
    _ => l10n.recapTargetEqual(amount, unit),
  }.trim();
}

/// Whether a goal's week went well.
bool recapWentWell(RecapGoalStatus? status) =>
    status == RecapGoalStatus.done || status == RecapGoalStatus.onTrack;

/// Whether a goal's week could be judged.
bool recapJudged(RecapGoalStatus? status) =>
    recapWentWell(status) ||
    status == RecapGoalStatus.behind ||
    status == RecapGoalStatus.offTrack;

/// A goal's week as a colour. Never the error colour: a goal that slipped
/// is in the behind colour, and one that couldn't be judged is muted
/// (FR-COACH-11, "Never guilt").
Color recapStatusColour(RecapGoalStatus? status) => switch (status) {
  RecapGoalStatus.done || RecapGoalStatus.onTrack => TokenColors.statusGood,
  RecapGoalStatus.behind ||
  RecapGoalStatus.offTrack => TokenColors.statusBehind,
  _ => TokenColors.textMuted,
};

/// A goal's week in a word.
String recapStatusWord(AppLocalizations l10n, RecapGoalStatus? status) =>
    switch (status) {
      RecapGoalStatus.done => l10n.recapStatusDone,
      RecapGoalStatus.onTrack => l10n.recapStatusOnTrack,
      RecapGoalStatus.behind ||
      RecapGoalStatus.offTrack => l10n.recapStatusBehind,
      RecapGoalStatus.tooEarly => l10n.recapStatusTooEarly,
      _ => l10n.recapStatusNoData,
    };

/// A moment in a line.
String recapMomentText(AppLocalizations l10n, RecapMoment m) {
  final name = m.name ?? '';
  final unit = m.unit ?? '';
  final value = goalAmount(m.value, unit);
  final count = m.count ?? 0;
  final weeks = m.cadence == RecapMomentCadence.weekly;
  return switch (m.kind) {
    RecapMomentKind.goalReached => l10n.recapMomentGoalReached(name),
    RecapMomentKind.milestoneReached => l10n.recapMomentMilestone(
      name,
      count,
      value,
      unit,
    ),
    RecapMomentKind.newLow => l10n.recapMomentNewLow(name, value, unit),
    RecapMomentKind.newHigh => l10n.recapMomentNewHigh(name, value, unit),
    RecapMomentKind.bestWeek => l10n.recapMomentBestWeek(name, value, unit),
    RecapMomentKind.streak || null =>
      weeks
          ? l10n.recapMomentStreakWeeks(name, count)
          : l10n.recapMomentStreakDays(name, count),
  }.trim();
}

/// The Next week line.
String recapNextText(AppLocalizations l10n, RecapNext next) {
  final name = next.name ?? '';
  final unit = next.unit ?? '';
  final amount = goalAmount(next.amount, unit);
  final due = recapDue(next.due);
  return switch (next.kind) {
    RecapNextKind.weekTarget =>
      next.comparator == RecapNextComparator.atMost
          ? l10n.recapNextWeekLimit(amount, unit, name)
          : l10n.recapNextWeekTarget(amount, unit, name),
    RecapNextKind.monthLeft =>
      next.comparator == RecapNextComparator.atMost
          ? l10n.recapNextMonthLimit(amount, unit, name)
          : l10n.recapNextMonthTarget(amount, unit, name),
    RecapNextKind.eachDay => l10n.recapNextEachDay(
      name,
      recapTarget(
        l10n,
        comparator: next.comparator?.value ?? 'AT_LEAST',
        target: next.amount,
        targetHigh: null,
        unit: unit,
      ),
    ),
    RecapNextKind.ticks =>
      next.amount == null
          ? l10n.recapNextTicks(name)
          : l10n.recapNextTicksDays(name, StatsFormat.whole(next.amount)),
    RecapNextKind.backToLine => l10n.recapNextBackToLine(
      amount,
      unit,
      name,
      due,
    ),
    RecapNextKind.keepMoving => l10n.recapNextKeepMoving(name),
    RecapNextKind.nextMilestone => l10n.recapNextMilestone(
      name,
      amount,
      unit,
      due,
    ),
    RecapNextKind.setGoals => l10n.recapNextSetGoals,
    RecapNextKind.nothingJudged => l10n.recapNextNothingJudged,
    RecapNextKind.keepGoing || null => l10n.recapNextKeepGoing,
  }.replaceAll('  ', ' ').trim();
}
