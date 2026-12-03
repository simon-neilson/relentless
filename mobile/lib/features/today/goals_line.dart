import 'package:intl/intl.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import 'goals_card.dart';

/// Today's line (FR-GOAL-13): how the day stands, in a sentence or two. The
/// server works it out from goal progress, with no AI; this words it. Null
/// when there's nothing to add, such as with no goals, where the card
/// already offers to set them.
String? goalsLineText(AppLocalizations l10n, TodayLine? line) {
  if (line == null) return null;
  final missing = switch (line.missing) {
    final m? => goalsLineItemText(l10n, TodayLineItem.fromJson(m.toJson())),
    null => null,
  };
  final total = line.total ?? 0;
  final good = line.onTrack ?? 0;
  return switch (line.kind) {
    TodayLineKind.attention => [
      for (final item in line.items ?? const <TodayLineItem>[])
        goalsLineItemText(l10n, item),
    ].join(' '),
    TodayLineKind.onTrack => [
      if (good == total)
        l10n.todayLineAllOnTrack(total)
      else
        l10n.todayLineSomeOnTrack(good, total),
      ?missing,
    ].join(' '),
    TodayLineKind.waiting => missing,
    TodayLineKind.noGoals || null => null,
  };
}

final _due = DateFormat('d MMMM');

/// One goal in the line, with what would put it right today.
String goalsLineItemText(AppLocalizations l10n, TodayLineItem item) {
  final name = item.name ?? '';
  final unit = item.unit ?? '';
  final amount = goalAmount(item.amount, unit);
  final due = switch (DateTime.tryParse(item.due ?? '')) {
    final d? => _due.format(d),
    null => '',
  };
  final text = switch (item.fix) {
    TodayLineItemFix.shortToday => l10n.todayLineShortToday(name, amount, unit),
    TodayLineItemFix.overToday => l10n.todayLineOverToday(name, amount, unit),
    TodayLineItemFix.shortThisWeek => l10n.todayLineShortWeek(
      name,
      amount,
      unit,
    ),
    TodayLineItemFix.overThisWeek => l10n.todayLineOverWeek(name, amount, unit),
    TodayLineItemFix.underADayThisWeek => l10n.todayLineUnderADay(
      name,
      amount,
      unit,
    ),
    TodayLineItemFix.overADayThisWeek => l10n.todayLineOverADay(
      name,
      amount,
      unit,
    ),
    TodayLineItemFix.aboveLine => l10n.todayLineAboveLine(
      name,
      amount,
      unit,
      due,
    ),
    TodayLineItemFix.belowLine => l10n.todayLineBelowLine(
      name,
      amount,
      unit,
      due,
    ),
    TodayLineItemFix.aboveTarget => l10n.todayLineAboveTarget(
      name,
      amount,
      unit,
    ),
    TodayLineItemFix.belowTarget => l10n.todayLineBelowTarget(
      name,
      amount,
      unit,
    ),
    TodayLineItemFix.tickToday => l10n.todayLineTick(name),
    TodayLineItemFix.noData => l10n.todayLineNoData(name),
    TodayLineItemFix.tooEarly => l10n.todayLineTooEarly(name),
    TodayLineItemFix.status || null => l10n.todayLineStatus(
      name,
      goalStatusLabel(l10n, switch (item.status) {
        final s? => GoalProgressStatus.fromJson(s.value),
        null => null,
      }),
    ),
  };
  // A goal with no unit leaves no gap.
  return text.replaceAll('  ', ' ');
}
