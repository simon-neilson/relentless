import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/motion.dart';
import '../../ui/section_label.dart';
import '../../ui/session_icons.dart';
import '../stats/stats_format.dart';
import '../today/goals_card.dart' show goalAmount;
import 'recap_data.dart';
import 'recap_pictures.dart';

/// The mood of a card (DESIGN.md §8, "Your week"): the colour of the glow
/// behind its hero, and how it moves (DESIGN.md §4, "Motion by mood").
enum RecapMood {
  good(TokenColors.statusGood),
  level(TokenColors.accentBlue),
  moments(TokenColors.accentLight),
  sessions(TokenColors.entryOut),
  figures(TokenColors.textTarget),
  soft(TokenColors.statusBehind),
  plain(TokenColors.accentBlue);

  const RecapMood(this.glow);

  final Color glow;

  /// A goal that slipped moves slowly and softly, with no count-up.
  MotionMood get motion => this == soft ? MotionMood.soft : MotionMood.win;

  /// How strongly the glow shows: faint for a goal that slipped.
  double get glowAlpha => this == soft ? 0.14 : 0.3;
}

/// One card of a week's story.
sealed class RecapCard {
  const RecapCard();

  RecapMood get mood;
}

final class RecapWeekCard extends RecapCard {
  const RecapWeekCard();

  @override
  RecapMood get mood => RecapMood.good;
}

final class RecapGoalCard extends RecapCard {
  const RecapGoalCard(this.goal);

  final RecapGoal goal;

  @override
  RecapMood get mood {
    final status = goal.status;
    if (status == RecapGoalStatus.behind ||
        status == RecapGoalStatus.offTrack) {
      return RecapMood.soft;
    }
    return switch (goal.figure) {
      RecapGoalFigure.changeByDate ||
      RecapGoalFigure.changeOngoing => RecapMood.level,
      RecapGoalFigure.noData || null => RecapMood.plain,
      _ => RecapMood.good,
    };
  }
}

final class RecapMomentsCard extends RecapCard {
  const RecapMomentsCard(this.moments);

  final List<RecapMoment> moments;

  @override
  RecapMood get mood => RecapMood.moments;
}

final class RecapSessionsCard extends RecapCard {
  const RecapSessionsCard(this.sessions);

  final WeekRecapSessions sessions;

  @override
  RecapMood get mood => RecapMood.sessions;
}

final class RecapFiguresCard extends RecapCard {
  const RecapFiguresCard(this.figures);

  final List<RecapFigure> figures;

  @override
  RecapMood get mood => RecapMood.figures;
}

final class RecapFoodCard extends RecapCard {
  const RecapFoodCard(this.food);

  final WeekRecapFood food;

  @override
  RecapMood get mood => RecapMood.plain;
}

final class RecapNextCard extends RecapCard {
  const RecapNextCard(this.next);

  final RecapNext next;

  @override
  RecapMood get mood => RecapMood.plain;
}

/// The week's cards in order, leaving out any with nothing to show
/// (FR-COACH-11).
List<RecapCard> recapCards(WeekRecap recap) {
  final sessions = recap.sessions;
  final food = recap.food;
  final moments = recap.moments ?? const <RecapMoment>[];
  final figures = recap.figures ?? const <RecapFigure>[];
  return [
    const RecapWeekCard(),
    for (final goal in recap.goals ?? const <RecapGoal>[]) RecapGoalCard(goal),
    if (moments.isNotEmpty) RecapMomentsCard(moments),
    if (sessions != null && (sessions.count ?? 0) > 0)
      RecapSessionsCard(sessions),
    if (figures.isNotEmpty) RecapFiguresCard(figures),
    if (food != null && (food.daysLogged ?? 0) > 0) RecapFoodCard(food),
    RecapNextCard(recap.next ?? const RecapNext(kind: RecapNextKind.keepGoing)),
  ];
}

/// A card's content: its label, one hero, a line under it, one picture and
/// its chips. [play] is true the first time the card shows, so it draws in.
class RecapCardView extends StatelessWidget {
  const RecapCardView({
    super.key,
    required this.card,
    required this.recap,
    this.play = true,
    this.forImage = false,
  });

  final RecapCard card;
  final WeekRecap recap;
  final bool play;

  /// For a shared image (FR-COACH-12): no buttons.
  final bool forImage;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final animate = play && card.mood.motion == MotionMood.win;
    return switch (card) {
      RecapWeekCard() => _weekCard(l10n, animate),
      RecapGoalCard(:final goal) => _goalCard(context, l10n, goal, animate),
      RecapMomentsCard(:final moments) => _momentsCard(l10n, moments),
      RecapSessionsCard(:final sessions) => _sessionsCard(l10n, sessions),
      RecapFiguresCard(:final figures) => _figuresCard(l10n, figures),
      RecapFoodCard(:final food) => _foodCard(l10n, food),
      RecapNextCard(:final next) => _nextCard(l10n, next),
    };
  }

  Widget _weekCard(AppLocalizations l10n, bool animate) {
    final total = recap.goalsTotal ?? 0;
    final onTrack = recap.goalsOnTrack ?? 0;
    final more = recap.moreGoals ?? 0;
    final dates = recapDates(recap.weekStart, recap.weekEnd);
    if (total == 0) {
      final days = recap.daysWithData ?? 0;
      return _Layout(
        label: '${l10n.recapTitle} · $dates',
        hero: _Hero(value: days, animate: animate),
        sub: l10n.recapDaysWithDataSub(days),
        picture: RecapRing(
          statuses: const [],
          play: animate,
          child: const Icon(
            LucideIcons.calendarCheck,
            size: 40,
            color: TokenColors.accentLight,
          ),
        ),
      );
    }
    final statuses = [
      for (final g in recap.goals ?? const <RecapGoal>[]) g.status,
    ];
    return _Layout(
      label: '${l10n.recapTitle} · $dates',
      hero: _Hero(
        value: onTrack,
        text: l10n.recapOfTotal('$onTrack', '$total'),
        animate: animate,
      ),
      sub: l10n.recapVerdictSub(total),
      picture: Center(
        child: RecapRing(statuses: statuses, play: animate),
      ),
      footer: more > 0 ? l10n.recapMoreGoals(more) : null,
    );
  }

  Widget _goalCard(
    BuildContext context,
    AppLocalizations l10n,
    RecapGoal goal,
    bool animate,
  ) {
    final (hero, sub, picture, line) = _goalFigure(l10n, goal, animate);
    return _Layout(
      label: goal.name ?? '',
      hero: hero,
      sub: sub,
      picture: picture,
      line: line,
      chips: _goalChips(l10n, goal),
      action: goal.id == null || forImage
          ? null
          : TextButton(
              onPressed: () => context.push(AppRoutes.todayGoal(goal.id!)),
              child: Text(l10n.recapOpenGoal),
            ),
    );
  }

  /// The goal's figure as its kind shows it: the hero, the line under it,
  /// its picture, and where it stands against its line.
  (Widget, String, Widget?, String?) _goalFigure(
    AppLocalizations l10n,
    RecapGoal goal,
    bool animate,
  ) {
    final unit = goal.unit ?? '';
    final days = goal.days ?? const <RecapDay>[];
    final target = _target(l10n, goal, unit);
    return switch (goal.figure) {
      RecapGoalFigure.daysMet => (
        _daysHero(l10n, goal, animate),
        l10n.recapDaysMetSub(target),
        RecapDayBars(days: days, target: goal.target, play: animate),
        null,
      ),
      RecapGoalFigure.daysTicked => (
        _daysHero(l10n, goal, animate),
        l10n.recapDaysTickedSub,
        RecapDayDots(days: days),
        null,
      ),
      RecapGoalFigure.weekTotal => (
        _Hero(
          value: goal.value ?? 0,
          text: goalAmount(goal.value, unit),
          animate: animate,
        ),
        l10n.recapWeekTotalSub(unit, target).trim(),
        RecapDayBars(days: days, play: animate),
        null,
      ),
      RecapGoalFigure.monthSoFar => (
        _Hero(
          value: goal.value ?? 0,
          text: goalAmount(goal.value, unit),
          animate: animate,
        ),
        l10n.recapMonthSoFarSub(unit, target).trim(),
        RecapDayBars(days: days, play: animate),
        null,
      ),
      RecapGoalFigure.changeByDate ||
      RecapGoalFigure.changeOngoing => _changeFigure(l10n, goal, animate),
      RecapGoalFigure.noData || null => (
        const _Hero(value: 0, text: StatsFormat.missing, animate: false),
        l10n.recapNoDataSub,
        null,
        null,
      ),
    };
  }

  /// The goal's target in words.
  static String _target(AppLocalizations l10n, RecapGoal goal, String unit) =>
      recapTarget(
        l10n,
        comparator: goal.comparator?.value ?? 'AT_LEAST',
        target: goal.target,
        targetHigh: goal.targetHigh,
        unit: unit,
      );

  /// Days met, of the days judged.
  static Widget _daysHero(AppLocalizations l10n, RecapGoal goal, bool animate) {
    final met = goal.daysMet ?? 0;
    final judged = goal.daysJudged ?? 0;
    return _Hero(
      value: met,
      text: l10n.recapOfTotal('$met', '$judged'),
      animate: animate,
    );
  }

  /// A change goal: how far it moved, its level line, and, with a date,
  /// where it stands against its line.
  (Widget, String, Widget?, String?) _changeFigure(
    AppLocalizations l10n,
    RecapGoal goal,
    bool animate,
  ) => (
    _Hero(
      value: goal.change ?? 0,
      text: goal.change == null
          ? StatsFormat.missing
          : StatsFormat.change(goal.change),
      animate: false,
    ),
    l10n.recapChangeSub(goal.unit ?? '').trim(),
    RecapLevelLine(days: goal.days ?? const <RecapDay>[], play: animate),
    goal.figure == RecapGoalFigure.changeByDate ? _lineText(l10n, goal) : null,
  );

  /// How the goal went, and its streak once it's three long.
  List<Widget> _goalChips(AppLocalizations l10n, RecapGoal goal) {
    final streak = goal.streak ?? 0;
    return [
      _Chip(
        icon: recapWentWell(goal.status)
            ? LucideIcons.circleCheck
            : recapJudged(goal.status)
            ? LucideIcons.circleDashed
            : LucideIcons.circleMinus,
        text: recapStatusWord(l10n, goal.status),
        colour: recapStatusColour(goal.status),
      ),
      if (streak >= 3)
        _Chip(
          icon: LucideIcons.flame,
          text: goal.cadence == RecapGoalCadence.weekly
              ? l10n.recapStreakWeeks(streak)
              : l10n.recapStreakDays(streak),
          colour: TokenColors.accentLight,
        ),
    ];
  }

  String? _lineText(AppLocalizations l10n, RecapGoal goal) {
    final ahead = goal.aheadOfLine;
    if (ahead == null) return null;
    final unit = goal.unit ?? '';
    final due = recapDue(goal.due);
    if (ahead.abs() < 0.05) return l10n.recapOnTheLine(due);
    final amount = goalAmount(ahead.abs(), unit);
    return ahead > 0
        ? l10n.recapAheadOfLine(amount, unit, due).replaceAll('  ', ' ')
        : l10n.recapToTheLine(amount, unit, due).replaceAll('  ', ' ');
  }

  Widget _momentsCard(AppLocalizations l10n, List<RecapMoment> moments) {
    final first = moments.first;
    final heroText = switch (first.kind) {
      RecapMomentKind.streak => '${first.count ?? 0}',
      RecapMomentKind.goalReached => null,
      _ => goalAmount(first.value, first.unit ?? ''),
    };
    return _Layout(
      label: l10n.recapMomentsTitle,
      hero: heroText == null
          ? const Icon(
              LucideIcons.trophy,
              size: 64,
              color: TokenColors.accentLight,
            )
          : _Hero(value: 0, text: heroText, animate: false),
      sub: recapMomentText(l10n, first),
      lines: [for (final m in moments.skip(1)) recapMomentText(l10n, m)],
    );
  }

  Widget _sessionsCard(AppLocalizations l10n, WeekRecapSessions sessions) {
    final count = sessions.count ?? 0;
    final start = DateTime.tryParse(recap.weekStart ?? '');
    return _Layout(
      label: l10n.recapSessionsTitle,
      hero: _Hero(value: count, animate: play),
      sub: l10n.recapSessionsSub(count, recapDuration(l10n, sessions.minutes)),
      picture: start == null
          ? null
          : RecapSessionDays(weekStart: start, days: {...?sessions.days}),
      rows: [
        for (final c in sessions.categories ?? const <RecapCategory>[])
          _Row(
            icon: sessionIcon(c.icon),
            name: c.name ?? '',
            value: l10n.recapSessionLine(
              c.count ?? 0,
              recapDuration(l10n, c.minutes),
            ),
          ),
      ],
    );
  }

  Widget _figuresCard(AppLocalizations l10n, List<RecapFigure> figures) {
    String against(RecapFigure f) {
      final amount = goalAmount(f.change?.abs(), f.unit ?? '');
      return switch (f.against) {
        RecapFigureAgainst.above => l10n.recapAboveUsual(amount),
        RecapFigureAgainst.below => l10n.recapBelowUsual(amount),
        RecapFigureAgainst.within => l10n.recapWithinUsual,
        RecapFigureAgainst.unknown || null => l10n.recapUsualUnknown,
      };
    }

    final first = figures.first;
    return _Layout(
      label: l10n.recapFiguresTitle,
      hero: _Hero(
        value: first.average ?? 0,
        text: goalAmount(first.average, first.unit ?? ''),
        animate: false,
      ),
      sub: '${first.name ?? ''} · ${against(first)}',
      rows: [
        for (final f in figures.skip(1))
          _Row(
            name: f.name ?? '',
            value: l10n
                .recapFigureADay(
                  goalAmount(f.average, f.unit ?? ''),
                  f.unit ?? '',
                )
                .replaceAll('  ', ' '),
            note: against(f),
          ),
      ],
    );
  }

  Widget _foodCard(AppLocalizations l10n, WeekRecapFood food) {
    final balance = food.averageBalance;
    return _Layout(
      label: l10n.recapFoodTitle,
      hero: _Hero(
        value: food.averageKcal ?? 0,
        text: StatsFormat.whole(food.averageKcal),
        animate: false,
      ),
      sub: l10n.recapFoodSub(food.daysLogged ?? 0),
      lines: [
        if (food.averageProtein case final p?)
          l10n.recapFoodProtein(StatsFormat.whole(p)),
        if (balance != null)
          l10n.recapFoodBalance(StatsFormat.change(balance, places: 0)),
      ],
    );
  }

  Widget _nextCard(AppLocalizations l10n, RecapNext next) {
    final soft =
        next.kind != RecapNextKind.keepGoing &&
        next.kind != RecapNextKind.nextMilestone;
    return _Layout(
      label: l10n.recapNextTitle,
      hero: Icon(
        soft ? LucideIcons.compass : LucideIcons.sparkles,
        size: 64,
        color: TokenColors.accentLight,
      ),
      sub: recapNextText(l10n, next),
    );
  }
}

/// A card's layout: label at the top, the hero and its line in the middle,
/// the picture, then any chips, rows and lines.
class _Layout extends StatelessWidget {
  const _Layout({
    required this.label,
    required this.hero,
    required this.sub,
    this.picture,
    this.line,
    this.chips = const [],
    this.rows = const [],
    this.lines = const [],
    this.footer,
    this.action,
  });

  final String label;
  final Widget hero;
  final String sub;
  final Widget? picture;
  final String? line;
  final List<Widget> chips;
  final List<Widget> rows;
  final List<String> lines;
  final String? footer;
  final Widget? action;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        SectionLabel(label),
        const SizedBox(height: TokenSpace.s28),
        hero,
        const SizedBox(height: TokenSpace.s8),
        Text(
          sub,
          style: TokenText.title.copyWith(color: TokenColors.textPrimary),
        ),
        if (line != null) ...[
          const SizedBox(height: TokenSpace.s8),
          Text(
            line!,
            style: TokenText.body.copyWith(color: TokenColors.textMuted),
          ),
        ],
        if (picture != null) ...[
          const SizedBox(height: TokenSpace.s28),
          picture!,
        ],
        if (chips.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s20),
          Wrap(
            spacing: TokenSpace.s8,
            runSpacing: TokenSpace.s8,
            children: chips,
          ),
        ],
        if (rows.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s20),
          ...rows,
        ],
        for (final text in lines) ...[
          const SizedBox(height: TokenSpace.s10),
          Text(
            text,
            style: TokenText.body.copyWith(color: TokenColors.textPrimary),
          ),
        ],
        if (footer != null) ...[
          const SizedBox(height: TokenSpace.s20),
          Text(
            footer!,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
        ],
        if (action != null) ...[
          const SizedBox(height: TokenSpace.s12),
          Align(alignment: Alignment.centerLeft, child: action),
        ],
      ],
    );
  }
}

/// The card's one big number, counting up on a win the first time it shows.
class _Hero extends StatelessWidget {
  const _Hero({required this.value, this.text, required this.animate});

  final num value;
  final String? text;
  final bool animate;

  @override
  Widget build(BuildContext context) {
    final style = TokenText.displayHero.copyWith(
      color: TokenColors.textPrimary,
    );
    final shown = text;
    // A figure written as words, such as "6 of 7", shows as it is.
    if (shown != null || !animate) {
      return Text(shown ?? StatsFormat.whole(value), style: style);
    }
    return AnimatedFigure(
      value: value,
      format: StatsFormat.whole,
      style: style,
      revealFrom: 0,
    );
  }
}

class _Chip extends StatelessWidget {
  const _Chip({required this.icon, required this.text, required this.colour});

  final IconData icon;
  final String text;
  final Color colour;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(
        horizontal: TokenSpace.s12,
        vertical: TokenSpace.s8,
      ),
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.pill),
        border: Border.all(color: TokenColors.borderGlass),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(icon, size: 16, color: colour),
          const SizedBox(width: TokenSpace.s8),
          Text(
            text,
            style: TokenText.bodyS.copyWith(color: TokenColors.textPrimary),
          ),
        ],
      ),
    );
  }
}

class _Row extends StatelessWidget {
  const _Row({this.icon, required this.name, required this.value, this.note});

  final IconData? icon;
  final String name;
  final String value;
  final String? note;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (icon != null) ...[
            Icon(icon, size: 20, color: TokenColors.entryOut),
            const SizedBox(width: TokenSpace.s12),
          ],
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  name,
                  style: TokenText.body.copyWith(
                    color: TokenColors.textPrimary,
                  ),
                ),
                if (note != null)
                  Text(
                    note!,
                    style: TokenText.bodyS.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
              ],
            ),
          ),
          const SizedBox(width: TokenSpace.s12),
          Text(
            value,
            style: TokenText.body.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }
}
