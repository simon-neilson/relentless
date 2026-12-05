import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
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
  final text =
      _amountText(l10n, item, name) ??
      switch (item.fix) {
        TodayLineItemFix.tickToday => l10n.todayLineTick(name),
        TodayLineItemFix.noData => l10n.todayLineNoData(name),
        TodayLineItemFix.tooEarly => l10n.todayLineTooEarly(name),
        _ => l10n.todayLineStatus(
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

/// The words for a fix that names an amount, or null for one that doesn't.
String? _amountText(AppLocalizations l10n, TodayLineItem item, String name) {
  final amount = goalAmount(item.amount, item.unit ?? '');
  final unit = goalUnit(item.amount, item.unit ?? '');
  String due() => switch (DateTime.tryParse(item.due ?? '')) {
    final d? => _due.format(d),
    null => '',
  };
  return switch (item.fix) {
    TodayLineItemFix.shortToday => l10n.todayLineShortToday(name, amount, unit),
    TodayLineItemFix.overToday => l10n.todayLineOverToday(name, amount, unit),
    TodayLineItemFix.shortThisWeek => l10n.todayLineShortWeek(
      name,
      amount,
      unit,
    ),
    TodayLineItemFix.overThisWeek => l10n.todayLineOverWeek(name, amount, unit),
    TodayLineItemFix.shortThisMonth => l10n.todayLineShortMonth(
      name,
      amount,
      unit,
    ),
    TodayLineItemFix.overThisMonth => l10n.todayLineOverMonth(
      name,
      amount,
      unit,
    ),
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
    _ => _targetText(l10n, item, name, amount, unit, due),
  };
}

/// The words for a fix against a by-date goal's line or its target.
String? _targetText(
  AppLocalizations l10n,
  TodayLineItem item,
  String name,
  String amount,
  String unit,
  String Function() due,
) => switch (item.fix) {
  TodayLineItemFix.aboveLine => l10n.todayLineAboveLine(
    name,
    amount,
    unit,
    due(),
  ),
  TodayLineItemFix.belowLine => l10n.todayLineBelowLine(
    name,
    amount,
    unit,
    due(),
  ),
  TodayLineItemFix.aboveTarget => l10n.todayLineAboveTarget(name, amount, unit),
  TodayLineItemFix.belowTarget => l10n.todayLineBelowTarget(name, amount, unit),
  _ => null,
};

/// Today's line as styled text for the goal hero (DESIGN.md §6 `GoalHero`):
/// the same words as [goalsLineText], with each goal's figure in 700 and the
/// goal to watch, the first one behind or off track, named in its status
/// colour after an alert icon. [goals] gives each goal's severity, for its
/// colour. Null when there's nothing to say.
InlineSpan? goalsLineSpan(
  AppLocalizations l10n,
  TodayLine? line, {
  List<GoalProgress> goals = const [],
}) {
  if (line == null) return null;
  final parts = _lineParts(l10n, line);
  if (parts.isEmpty) return null;

  final watch = parts
      .map((p) => p.$2)
      .nonNulls
      .where(
        (i) =>
            i.status == TodayLineItemStatus.behind ||
            i.status == TodayLineItemStatus.offTrack,
      )
      .firstOrNull;
  final spans = <InlineSpan>[];
  for (final (i, (text, item)) in parts.indexed) {
    if (i > 0) spans.add(const TextSpan(text: ' '));
    if (item == null) {
      spans.add(TextSpan(text: text));
      continue;
    }
    spans.addAll(_itemSpans(text, item, identical(item, watch), goals));
  }
  return TextSpan(children: spans);
}

const _strong = TextStyle(fontWeight: FontWeight.w700);

/// Each part of the line: words, or one goal's words with the goal behind
/// them.
List<(String, TodayLineItem?)> _lineParts(
  AppLocalizations l10n,
  TodayLine line,
) {
  final total = line.total ?? 0;
  final good = line.onTrack ?? 0;
  final missing = switch (line.missing) {
    final m? => TodayLineItem.fromJson(m.toJson()),
    null => null,
  };
  return switch (line.kind) {
    TodayLineKind.attention => [
      for (final item in line.items ?? const <TodayLineItem>[])
        (goalsLineItemText(l10n, item), item),
    ],
    TodayLineKind.onTrack => [
      (
        good == total
            ? l10n.todayLineAllOnTrack(total)
            : l10n.todayLineSomeOnTrack(good, total),
        null,
      ),
      if (missing != null) (goalsLineItemText(l10n, missing), missing),
    ],
    TodayLineKind.waiting when missing != null => [
      (goalsLineItemText(l10n, missing), missing),
    ],
    _ => const [],
  };
}

/// One goal's words: the goal to watch named in its colour after an alert
/// icon, and its figure, with its unit, in 700.
List<InlineSpan> _itemSpans(
  String text,
  TodayLineItem item,
  bool watched,
  List<GoalProgress> goals,
) {
  final spans = <InlineSpan>[];
  var rest = text;
  final name = item.name ?? '';
  if (watched && name.isNotEmpty && rest.startsWith(name)) {
    spans.addAll(_watchedName(item, name, goals));
    rest = rest.substring(name.length);
  }
  final amount = item.amount == null
      ? ''
      : goalAmount(item.amount, item.unit ?? '');
  final at = amount.isEmpty ? -1 : rest.indexOf(amount);
  if (at < 0) return spans..add(TextSpan(text: rest));
  final end = at + amount.length;
  // The unit goes with its figure: "1,580 steps".
  final unit = goalUnit(item.amount, item.unit ?? '');
  final withUnit = unit.isNotEmpty && rest.startsWith(' $unit', end)
      ? end + unit.length + 1
      : end;
  return spans
    ..add(TextSpan(text: rest.substring(0, at)))
    ..add(TextSpan(text: rest.substring(at, withUnit), style: _strong))
    ..add(TextSpan(text: rest.substring(withUnit)));
}

List<InlineSpan> _watchedName(
  TodayLineItem item,
  String name,
  List<GoalProgress> goals,
) {
  final severity = goals
      .where((g) => g.id != null && g.id == item.goalId)
      .firstOrNull
      ?.severity;
  final colour = goalStatusColour(
    GoalProgressStatus.fromJson(item.status!.value),
    severity,
  );
  return [
    WidgetSpan(
      alignment: PlaceholderAlignment.middle,
      child: Padding(
        padding: const EdgeInsets.only(right: TokenSpace.s4),
        child: Icon(LucideIcons.circleAlert, size: 15, color: colour),
      ),
    ),
    TextSpan(
      text: name,
      style: _strong.copyWith(color: colour),
    ),
  ];
}
