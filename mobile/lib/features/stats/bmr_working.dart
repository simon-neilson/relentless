import 'dart:math' as math;

import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:intl/intl.dart' show DateFormat;
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import 'body_units.dart';
import 'stats_format.dart';

/// Resting burn's answer, under the figure (SPEC FR-TRD-06, DESIGN.md "Show the
/// working"): what it is, how sure it is, why in two lines, the one thing to
/// do, and anything else to know. The next step sits straight under the why,
/// so it's on the first screen whatever notes follow. The server writes every
/// sentence, the same for the phone and the web; this lays them out.
class BmrWorkingView extends StatelessWidget {
  const BmrWorkingView({super.key, required this.explanation});

  final Explanation explanation;

  @override
  Widget build(BuildContext context) {
    final b = explanation.bmr!;
    final about = b.about ?? '';
    final next = b.next ?? '';
    final sure = b.flag != null || b.confidenceLabel != null;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (about.isNotEmpty)
          Text(
            about,
            style: workingProse(
              TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ),
        if (sure) ...[
          const SizedBox(height: TokenSpace.s10),
          BmrConfidenceLine(b: b),
        ],
        for (final line in b.why ?? const <String>[]) ...[
          const SizedBox(height: TokenSpace.s10),
          Text(line, style: workingProse(TokenText.body)),
        ],
        if (next.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s14),
          _Next(next),
        ],
        for (final (i, note) in (b.notes ?? const <String>[]).indexed) ...[
          SizedBox(height: i == 0 ? TokenSpace.s14 : TokenSpace.s10),
          WorkingNote(note),
        ],
      ],
    );
  }
}

/// Resting burn's pictures, under the answer: the one equation with the
/// person's numbers, the days that count, the weigh-ins and the line the
/// weight change is read along, how far the days moved the figure, and the
/// figure over the last weeks. Each is left out when there's nothing to draw.
class BmrPictures extends StatelessWidget {
  const BmrPictures({super.key, required this.explanation});

  final Explanation explanation;

  @override
  Widget build(BuildContext context) {
    final b = explanation.bmr!;
    final cards = <Widget>[
      if (b.equation != null) _EquationCard(b: b),
      if (b.daysTitle != null && (b.days ?? const <BmrDay>[]).isNotEmpty)
        _DaysCard(b: b),
      if (_WeighIns.of(explanation).worthDrawing)
        _WeighInsCard(explanation: explanation),
      if ((b.scale ?? const <BmrScaleRow>[]).isNotEmpty) _ScaleCard(b: b),
      if (b.historyTitle != null &&
          (b.history ?? const <BmrHistoryDay>[]).length > 1)
        _HistoryCard(b: b),
    ];
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (final card in cards) ...[
          const SizedBox(height: TokenLayout.cardGap),
          card,
        ],
      ],
    );
  }
}

String _kcal(num? value) => StatsFormat.whole(value);

/// To the nearest ten, as the sheet's sentences give a range.
String _toTen(num value) => StatsFormat.whole((value / 10).round() * 10);

/// A date as the sheet's sentences give it: 3 June.
final _dayMonth = DateFormat('d MMMM', 'en_AU');

String _day(String? date) =>
    date == null ? '' : _dayMonth.format(ApiDate.parse(date));

/// A date as a whole number of days, so a day is a day whatever the clocks do.
int _dayNumber(DateTime d) =>
    DateTime.utc(d.year, d.month, d.day).millisecondsSinceEpoch ~/ 86400000;

/// Whether what these days say is marked as doubtful: too far from the figure
/// to be taken at its word, or a figure that looks too low or too high.
bool _doubted(ExplanationBmr b) => (b.held ?? false) || b.flag != null;

/// A style for a sentence. The app's text styles draw every figure the same
/// width, which is right for a column of numbers and wrong in prose, where it
/// also spreads a hyphen out, so "weigh-ins" reads "weigh - ins".
TextStyle workingProse(TextStyle style) =>
    style.copyWith(fontFeatures: const []);

TextStyle get _muted => workingProse(
  TokenText.caption.copyWith(color: TokenColors.textMuted, height: 1.4),
);

// ---------------------------------------------------------------------------
// How sure it is, and what to do

/// How much the figure can be leaned on, as bars and words, with its give or
/// take; or what's flagged about it. A figure nothing has checked lately has a
/// clock in place of the bars: its words say since when, and bars beside them
/// would say it's as sure as ever. Under the figure on the sheet, and at the
/// top of Ask about this figure.
class BmrConfidenceLine extends StatelessWidget {
  const BmrConfidenceLine({super.key, required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final flag = b.flag;
    if (flag != null) {
      return Row(
        children: [
          const Icon(
            LucideIcons.triangleAlert,
            size: 16,
            color: TokenColors.statusWarning,
          ),
          const SizedBox(width: TokenSpace.s8),
          Expanded(
            child: Text(
              flag,
              style: TokenText.bodyS.copyWith(
                color: TokenColors.statusWarning,
                fontWeight: FontWeight.w600,
              ),
            ),
          ),
        ],
      );
    }
    final label = b.confidenceLabel;
    if (label == null) return const SizedBox.shrink();
    final level = switch (b.confidence) {
      BmrWorkingConfidence.firm => 3,
      BmrWorkingConfidence.early => 2,
      _ => 1,
    };
    return Wrap(
      crossAxisAlignment: WrapCrossAlignment.center,
      spacing: TokenSpace.s8,
      runSpacing: TokenSpace.s4,
      children: [
        if (b.lastChecked != null)
          const ExcludeSemantics(
            child: Icon(
              LucideIcons.clock,
              size: 16,
              color: TokenColors.textMuted,
            ),
          )
        else
          _Strength(level: level),
        Text(
          label,
          style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
        ),
        if (b.plusMinus != null)
          Text(
            l10n.workingGiveOrTake(_kcal(b.plusMinus)),
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
      ],
    );
  }
}

/// Three bars, like a signal: one for a rough estimate, two for an early
/// read, three for a firm one.
class _Strength extends StatelessWidget {
  const _Strength({required this.level});

  final int level;

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      child: Row(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.end,
        children: [
          for (var i = 1; i <= 3; i++) ...[
            if (i > 1) const SizedBox(width: TokenSpace.s4 / 2),
            Container(
              width: TokenSpace.s4,
              height: TokenSpace.s4 * (i + 1),
              decoration: BoxDecoration(
                color: i <= level
                    ? TokenColors.accentLight
                    : TokenColors.textMuted.withValues(alpha: 0.3),
                borderRadius: BorderRadius.circular(1.5),
              ),
            ),
          ],
        ],
      ),
    );
  }
}

/// The one thing to do about the figure, set apart by an accent edge.
class _Next extends StatelessWidget {
  const _Next(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Container(
      padding: const EdgeInsets.only(left: TokenSpace.s12),
      decoration: const BoxDecoration(
        border: Border(
          left: BorderSide(color: TokenColors.accentLight, width: 3),
        ),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.workingNext),
          const SizedBox(height: TokenSpace.s4),
          Text(text, style: workingProse(TokenText.body)),
        ],
      ),
    );
  }
}

/// A note on a working sheet: a tile with an info icon, or a warning one.
class WorkingNote extends StatelessWidget {
  const WorkingNote(this.text, {super.key, this.warning = false});

  final String text;
  final bool warning;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(TokenSpace.s12),
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        border: Border.all(
          color: warning ? TokenColors.statusWarning : TokenColors.borderGlass,
        ),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(
            warning ? LucideIcons.triangleAlert : LucideIcons.info,
            size: 18,
            color: warning
                ? TokenColors.statusWarning
                : TokenColors.accentLight,
          ),
          const SizedBox(width: TokenSpace.s10),
          Expanded(child: Text(text, style: workingProse(TokenText.bodyS))),
        ],
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// The one equation

class _EquationCard extends StatelessWidget {
  const _EquationCard({required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final equation = b.equation!;
    final known = equation.known ?? false;
    final caption = equation.caption ?? '';
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          BmrEquationHeading(b: b),
          if (known) ...[
            const SizedBox(height: TokenSpace.s12),
            BmrEquationRow(b: b),
          ],
          if (caption.isNotEmpty) ...[
            const SizedBox(height: TokenSpace.s12),
            Text(caption, style: _muted),
          ],
          if (equation.weightLine case final line?) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(line, style: _muted),
          ],
        ],
      ),
    );
  }
}

/// What the equation's tiles are of, and their unit: every tile is in kcal a
/// day, said once.
class BmrEquationHeading extends StatelessWidget {
  const BmrEquationHeading({super.key, required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final equation = b.equation;
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Expanded(child: SectionLabel(equation?.heading ?? '')),
        if (equation?.known ?? false) ...[
          const SizedBox(width: TokenSpace.s8),
          Text(
            l10n.workingPerDay,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ],
    );
  }
}

/// The one equation resting burn is solved from, as tiles: eaten − (resting +
/// active) = weight change, for an average day. Resting and active sit
/// together as what was burned, and resting, the one that isn't measured, is
/// the tile that stands out, named for the days it's worked out over so it
/// isn't taken for the day's resting burn. Shown on the sheet and at the top
/// of Ask about this figure (FR-TRD-11).
class BmrEquationRow extends ConsumerWidget {
  const BmrEquationRow({super.key, required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // The server gives the weights in the body-weight unit (FR-MEAS-02).
    final weightUnit = ref.watch(bodyWeightUnitProvider).symbol(l10n);
    final e = b.equation!;
    EquationTerm term(
      String? value,
      String label,
      Color color, {
      String? sub,
    }) => EquationTerm(
      value ?? '?',
      label,
      value == null ? _unknown : color,
      sub: value == null ? null : sub,
    );
    final eaten = term(
      e.eaten == null ? null : _kcal(e.eaten),
      l10n.workingTermEaten,
      TokenColors.entryIn,
    );
    final resting = term(
      e.resting == null ? null : _kcal(e.resting),
      e.restingLabel ?? l10n.workingTermResting,
      _doubted(b) ? TokenColors.statusWarning : TokenColors.accentLight,
    );
    final active = term(
      e.active == null ? null : _kcal(e.active),
      l10n.workingTermActive,
      TokenColors.entryOut,
    );
    final change = term(
      e.weightChange == null
          ? null
          : StatsFormat.change(e.weightChange, places: 0),
      l10n.workingTermWeightChange,
      TokenColors.chartWeight,
      // The tile is in kcal a day like the rest; the kilos it stands for sit
      // under it, so nobody has to wonder what the number is of.
      sub: b.weightChange == null
          ? null
          : l10n.workingTermKg(
              StatsFormat.change(b.weightChange, places: 2),
              weightUnit,
            ),
    );
    return Semantics(
      label: l10n.workingBmrEquationLabel(
        eaten.value,
        resting.value,
        active.value,
        change.value,
      ),
      excludeSemantics: true,
      child: IntrinsicHeight(
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Expanded(flex: 10, child: _TermTile(term: eaten)),
            const _Operator('−'),
            Expanded(
              flex: 26,
              child: Container(
                padding: const EdgeInsets.fromLTRB(6, 4, 6, 6),
                decoration: BoxDecoration(
                  borderRadius: BorderRadius.circular(TokenRadius.chip + 4),
                  border: Border.all(color: TokenColors.borderGlass),
                ),
                child: Column(
                  children: [
                    // The bracket is named, and given no total: what these days
                    // put resting at isn't the figure the app goes by, so
                    // their sum would be a number of nothing.
                    Text(
                      l10n.workingTermBurned,
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                    const SizedBox(height: TokenSpace.s4),
                    Expanded(
                      child: Row(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          Expanded(
                            flex: 6,
                            child: _TermTile(
                              term: resting,
                              filled: e.resting != null,
                            ),
                          ),
                          const _Operator('+'),
                          Expanded(flex: 5, child: _TermTile(term: active)),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
            const _Operator('='),
            Expanded(flex: 10, child: _TermTile(term: change)),
          ],
        ),
      ),
    );
  }

  /// A term with nothing to put in it yet.
  static final _unknown = TokenColors.textMuted.withValues(alpha: 0.7);
}

/// One tile of an [EquationRow]: its value, its label and its colour, and
/// under the label, where it helps, the same thing in another unit.
class EquationTerm {
  const EquationTerm(this.value, this.label, this.color, {this.sub});

  final String value;
  final String label;
  final Color color;
  final String? sub;
}

/// An equation as tiles, such as steps + workouts = active burn.
class EquationRow extends StatelessWidget {
  const EquationRow({
    super.key,
    required this.terms,
    required this.operators,
    required this.result,
    required this.warning,
  });

  final List<EquationTerm> terms;
  final List<String> operators;
  final EquationTerm result;
  final bool warning;

  @override
  Widget build(BuildContext context) {
    final children = <Widget>[];
    for (var i = 0; i < terms.length; i++) {
      children.add(Expanded(child: _TermTile(term: terms[i])));
      children.add(_Operator(i < operators.length ? operators[i] : '='));
    }
    children.removeLast();
    children.add(const _Operator('='));
    children.add(Expanded(child: _TermTile(term: result, filled: true)));
    return Semantics(
      label: [
        for (var i = 0; i < terms.length; i++)
          '${i == 0 ? '' : '${operators[i - 1] == '+' ? 'plus' : 'minus'} '}${terms[i].value} ${terms[i].label}',
        'equals ${result.value} ${result.label}',
      ].join(', '),
      excludeSemantics: true,
      child: IntrinsicHeight(
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: children,
        ),
      ),
    );
  }
}

class _Operator extends StatelessWidget {
  const _Operator(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: 14,
      child: Center(
        child: Text(
          text,
          style: TokenText.title.copyWith(color: TokenColors.textMuted),
        ),
      ),
    );
  }
}

class _TermTile extends StatelessWidget {
  const _TermTile({required this.term, this.filled = false});

  final EquationTerm term;
  final bool filled;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(
        vertical: TokenSpace.s8,
        horizontal: TokenSpace.s4,
      ),
      decoration: BoxDecoration(
        color: filled
            ? term.color.withValues(alpha: 0.12)
            : TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.chip),
        border: Border.all(
          color: term.color.withValues(alpha: filled ? 0.9 : 0.5),
        ),
      ),
      child: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        children: [
          FittedBox(
            fit: BoxFit.scaleDown,
            child: Text(
              term.value,
              style: TokenText.title.copyWith(color: term.color),
            ),
          ),
          Text(
            term.label,
            textAlign: TextAlign.center,
            style: TokenText.caption.copyWith(
              color: TokenColors.textMuted,
              height: 1.2,
            ),
          ),
          if (term.sub case final sub?)
            FittedBox(
              fit: BoxFit.scaleDown,
              child: Text(
                sub,
                style: TokenText.caption.copyWith(
                  color: TokenColors.textMuted,
                  height: 1.4,
                ),
              ),
            ),
        ],
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// The days that count

/// The days the weight change is read over, one square each: counted, filled
/// in later, not logged, or left out, with the dates they run between. Drawn
/// only when they aren't all the same, with the server's words on what that
/// does.
class _DaysCard extends StatelessWidget {
  const _DaysCard({required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final days = b.days ?? const <BmrDay>[];
    int count(BmrDayKind kind) => days.where((d) => d.kind == kind).length;
    final logged = count(BmrDayKind.logged);
    final later = count(BmrDayKind.filledLater);
    final none = count(BmrDayKind.notLogged);
    final leftOut = count(BmrDayKind.leftOut);
    final open = count(BmrDayKind.open);
    final title = b.daysTitle ?? '';
    // With an answer of their own, the filled squares are the days that count
    // in it. With none, they're only the days that are logged.
    final sum = b.equation?.resting != null;
    final from = days.isEmpty ? null : days.first.date;
    final to = days.isEmpty ? null : days.last.date;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(title),
          const SizedBox(height: TokenSpace.s10),
          ExcludeSemantics(child: _DaySquares(days: days)),
          if (from != null && to != null && from != to) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(l10n.workingDayRun(_day(from), _day(to)), style: _muted),
          ],
          const SizedBox(height: TokenSpace.s8),
          // The key counts each kind, so no sentence has to.
          _KeyRow([
            if (logged > 0)
              _KeyItem(
                _Mark.square,
                TokenColors.entryIn,
                sum
                    ? l10n.workingKeyCounted(logged)
                    : l10n.workingKeyLogged(logged),
              ),
            if (later > 0)
              _KeyItem(
                _Mark.dashedSquare,
                TokenColors.textMuted,
                (b.fromWeighIns ?? true)
                    ? l10n.workingKeyLaterNotCounted(later)
                    : l10n.workingKeyLater(later),
              ),
            if (none > 0)
              _KeyItem(
                _Mark.faintSquare,
                TokenColors.textMuted,
                l10n.workingKeyNotLogged(none),
              ),
            if (leftOut > 0)
              _KeyItem(
                _Mark.dotSquare,
                TokenColors.textMuted,
                l10n.workingKeyDaysLeftOut(leftOut),
              ),
            if (open > 0)
              _KeyItem(
                _Mark.faintSquare,
                TokenColors.textMuted,
                l10n.workingKeyOpen(open),
              ),
          ]),
          for (final note in b.dayNotes ?? const <String>[]) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(note, style: _muted),
          ],
        ],
      ),
    );
  }
}

class _DaySquares extends StatelessWidget {
  const _DaySquares({required this.days});

  final List<BmrDay> days;

  @override
  Widget build(BuildContext context) {
    final weekday = DateFormat('E', 'en_AU');
    final compact = days.length > 10;
    final squares = [
      for (final day in days)
        _DaySquare(
          kind: day.kind ?? BmrDayKind.notLogged,
          label: compact || day.date == null
              ? ''
              : weekday.format(ApiDate.parse(day.date!)).substring(0, 1),
        ),
    ];
    if (!compact) {
      return Row(
        children: [
          for (var i = 0; i < squares.length; i++) ...[
            if (i > 0) const SizedBox(width: 6),
            Expanded(child: squares[i]),
          ],
        ],
      );
    }
    return Wrap(
      spacing: 4,
      runSpacing: 4,
      children: [
        for (final s in squares) SizedBox(width: 18, height: 18, child: s),
      ],
    );
  }
}

class _DaySquare extends StatelessWidget {
  const _DaySquare({required this.kind, required this.label});

  final BmrDayKind kind;
  final String label;

  @override
  Widget build(BuildContext context) {
    final logged = kind == BmrDayKind.logged;
    final leftOut = kind == BmrDayKind.leftOut;
    final faint =
        kind == BmrDayKind.notLogged || kind == BmrDayKind.open || leftOut;
    final radius = label.isEmpty ? 5.0 : 8.0;
    return CustomPaint(
      painter: logged
          ? null
          : leftOut
          ? _CentreDotPainter(TokenColors.textMuted.withValues(alpha: 0.6))
          : _DashedBorderPainter(
              color: kind == BmrDayKind.filledLater
                  ? TokenColors.textMuted
                  : TokenColors.textMuted.withValues(alpha: 0.35),
              radius: radius,
            ),
      child: Container(
        height: label.isEmpty ? 18 : 30,
        decoration: BoxDecoration(
          color: logged ? TokenColors.entryIn.withValues(alpha: 0.3) : null,
          borderRadius: BorderRadius.circular(radius),
        ),
        alignment: Alignment.center,
        child: Text(
          // A day left out is a dot, with no letter over it.
          leftOut ? '' : label,
          style: TokenText.caption.copyWith(
            color: faint
                ? TokenColors.textMuted.withValues(alpha: 0.6)
                : TokenColors.textMuted,
          ),
        ),
      ),
    );
  }
}

class _DashedBorderPainter extends CustomPainter {
  _DashedBorderPainter({required this.color, required this.radius});

  final Color color;
  final double radius;

  @override
  void paint(Canvas canvas, Size size) {
    _dashedPath(
      canvas,
      Path()..addRRect(
        RRect.fromRectAndRadius(
          (Offset.zero & size).deflate(0.75),
          Radius.circular(radius),
        ),
      ),
      color,
      width: 1.5,
      dash: 3,
      gap: 3,
    );
  }

  @override
  bool shouldRepaint(_DashedBorderPainter old) =>
      old.color != color || old.radius != radius;
}

class _CentreDotPainter extends CustomPainter {
  _CentreDotPainter(this.color);

  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    canvas.drawCircle(size.center(Offset.zero), 1.8, Paint()..color = color);
  }

  @override
  bool shouldRepaint(_CentreDotPainter old) => old.color != color;
}

// ---------------------------------------------------------------------------
// The weigh-ins, and the line the weight change is read along

typedef _Point = (DateTime, double);

/// What the weigh-ins chart draws.
class _WeighIns {
  _WeighIns._({
    required this.used,
    required this.notUsed,
    required this.leftOut,
    required this.trend,
    required this.toCheck,
    required this.lines,
    required this.fromWeighIns,
  });

  /// The weigh-ins the change is read from: the ones on the line.
  final List<_Point> used;

  /// Weigh-ins that are right as far as anyone can tell, and not on the line.
  final List<_Point> notUsed;

  /// Weigh-ins left out as wrong.
  final List<_Point> leftOut;

  /// The weight trend, day by day, kept only where the sheet says it's behind
  /// the weigh-ins. Anywhere else it would be a line with no words to go with
  /// it.
  final List<_Point> trend;

  /// One of [used] that sits well off the line through the others.
  final _Point? toCheck;

  /// The line the change is read along: one straight stretch for each run of
  /// weigh-ins, or the one change read from the weight trend.
  final List<(_Point, _Point)> lines;

  /// Whether the change is read from the weigh-ins, not the weight trend.
  final bool fromWeighIns;

  /// A single weigh-in is a dot with nothing to compare it with, so no chart.
  bool get worthDrawing => used.length + notUsed.length + leftOut.length > 1;

  /// The first and last day the chart covers, as day numbers: the weigh-ins
  /// and the line through them set them.
  (int, int)? get daysShown {
    final days = [
      for (final p in [
        ...used,
        ...notUsed,
        ...leftOut,
        for (final line in lines) ...[line.$1, line.$2],
      ])
        _dayNumber(p.$1),
    ];
    return days.isEmpty ? null : (days.reduce(math.min), days.reduce(math.max));
  }

  /// The weight trend across the days shown, in date order.
  List<_Point> get trendShown {
    final shown = daysShown;
    if (shown == null) return const [];
    return [
      for (final p in trend)
        if (_dayNumber(p.$1) >= shown.$1 && _dayNumber(p.$1) <= shown.$2) p,
    ]..sort((a, c) => a.$1.compareTo(c.$1));
  }

  static _Point? _point(String? date, num? kg) =>
      date == null || kg == null ? null : (ApiDate.parse(date), kg.toDouble());

  static List<_Point> _points(List<BmrWeighIn>? weighIns) => [
    for (final w in weighIns ?? const <BmrWeighIn>[]) ?_point(w.date, w.kg),
  ];

  static _WeighIns of(Explanation e) {
    final b = e.bmr!;
    final fromWeighIns = b.fromWeighIns ?? true;
    final lines = <(_Point, _Point)>[
      for (final s in b.segments ?? const <BmrLineSegment>[])
        if ((_point(s.from, s.start), _point(s.to, s.end)) case (
          final a?,
          final z?,
        ))
          (a, z),
    ];
    if (lines.isEmpty && !fromWeighIns) {
      final from = _point(b.periodFrom, b.weightStart);
      final to = _point(b.periodTo, b.weightEnd);
      if (from != null && to != null) lines.add((from, to));
    }
    return _WeighIns._(
      used: _points(b.weighIns),
      notUsed: _points(b.weighInsApart),
      leftOut: _points(b.weighInsLeftOut),
      trend: [
        if (b.trendOff ?? false)
          for (final d in e.inputs ?? const <InputDay>[])
            ?_point(d.date, d.trend),
      ],
      toCheck: _point(b.weighInToCheck?.date, b.weighInToCheck?.kg),
      lines: lines,
      fromWeighIns: fromWeighIns,
    );
  }
}

/// The weigh-ins as dots and the line the change is read along; and, where the
/// weight trend disagrees with them, the trend dashed, so it shows how far
/// behind it is. Every mark is in the key.
class _WeighInsCard extends ConsumerWidget {
  const _WeighInsCard({required this.explanation});

  final Explanation explanation;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final b = explanation.bmr!;
    final data = _WeighIns.of(explanation);
    final heading = l10n.workingWeighInsHeading;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(heading),
          const SizedBox(height: TokenSpace.s10),
          Semantics(
            excludeSemantics: true,
            label: l10n.workingChartLabel(heading),
            child: SizedBox(
              height: 150,
              child: CustomPaint(
                size: Size.infinite,
                painter: _WeighInsPainter(
                  data,
                  ref.watch(bodyWeightUnitProvider).symbol(l10n),
                ),
              ),
            ),
          ),
          const SizedBox(height: TokenSpace.s8),
          _KeyRow([
            if (data.used.isNotEmpty)
              _KeyItem(
                _Mark.dot,
                TokenColors.accentLight,
                data.notUsed.isEmpty && data.leftOut.isEmpty
                    ? l10n.workingKeyWeighIns
                    : l10n.workingKeyWeighInsUsed,
              ),
            if (data.lines.isNotEmpty)
              _KeyItem(
                _Mark.line,
                TokenColors.chartWeight,
                data.fromWeighIns
                    ? l10n.workingKeyChange
                    : l10n.workingKeyChangeTrend,
              ),
            if (data.notUsed.isNotEmpty)
              _KeyItem(
                _Mark.hollowDot,
                TokenColors.textMuted,
                l10n.workingKeyNotUsed,
              ),
            if (data.leftOut.isNotEmpty)
              _KeyItem(
                _Mark.cross,
                TokenColors.statusWarning,
                l10n.workingKeyLeftOut,
              ),
            if (data.toCheck != null)
              _KeyItem(
                _Mark.ring,
                TokenColors.statusWarning,
                l10n.workingKeyToCheck,
              ),
            if (data.trendShown.length > 1)
              _KeyItem(
                _Mark.dashed,
                TokenColors.textMuted,
                l10n.workingKeyTrend,
              ),
          ]),
          if (b.weighInsNote case final note?) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(note, style: _muted),
          ],
        ],
      ),
    );
  }
}

class _WeighInsPainter extends CustomPainter {
  _WeighInsPainter(this.data, this.unit);

  /// The unit the weights are in: the body-weight unit (FR-MEAS-02).
  final String unit;

  final _WeighIns data;

  @override
  void paint(Canvas canvas, Size size) {
    // The weigh-ins set the days shown; the trend is drawn only across them.
    final shown = data.daysShown;
    if (shown == null) return;
    final (first, last) = shown;
    final span = math.max(1, last - first);
    final trend = data.trendShown;

    // The weigh-ins and the line through them set the scale.
    final values = [
      for (final p in [
        ...data.used,
        ...data.notUsed,
        for (final line in data.lines) ...[line.$1, line.$2],
      ])
        p.$2,
    ];
    final trendValues = [for (final p in trend) p.$2];
    final leftOut = [for (final p in data.leftOut) p.$2];
    if (values.isEmpty) values.addAll(trendValues);
    if (values.isEmpty) values.addAll(leftOut);
    var lo = values.reduce(math.min);
    var hi = values.reduce(math.max);
    // A weigh-in left out joins the scale when it's near it. A slip far off
    // would flatten everything else, so it's pinned to the edge instead. The
    // weight trend, where it's drawn, always joins: how far it sits from the
    // weigh-ins is what the picture is there to show.
    final reach = math.max(1.5, hi - lo);
    final joining = [
      for (final v in leftOut)
        if (v >= lo - reach && v <= hi + reach) v,
      ...trendValues,
    ];
    for (final v in joining) {
      lo = math.min(lo, v);
      hi = math.max(hi, v);
    }
    if (hi - lo < 1) {
      final mid = (hi + lo) / 2;
      lo = mid - 0.5;
      hi = mid + 0.5;
    }
    final step = _niceStep((hi - lo) / 3, const [0.5, 1, 2, 5, 10, 20, 50]);
    // Room above and below, so no dot or line sits on the chart's edge.
    final room = (hi - lo) * 0.08;
    lo -= room;
    hi += room;

    const left = 50.0;
    const right = 4.0;
    const top = 10.0;
    const bottom = 22.0;
    // Room at each end, so a dot on the first or last day clears the labels.
    const inset = 8.0;
    final w = size.width - left - right;
    final h = size.height - top - bottom;
    double x(DateTime d) =>
        left + inset + (w - 2 * inset) * (_dayNumber(d) - first) / span;
    double y(double v) => top + h - (v - lo) / (hi - lo) * h;

    final grid = Paint()
      ..color = TokenColors.chartGrid
      ..strokeWidth = 1;
    for (var v = (lo / step).ceil() * step; v <= hi + step / 100; v += step) {
      canvas.drawLine(Offset(left, y(v)), Offset(left + w, y(v)), grid);
      paintWorkingText(
        canvas,
        '${step < 1 ? StatsFormat.oneDp(v) : StatsFormat.whole(v)} $unit',
        Offset(0, y(v) - 7),
        TokenColors.textMuted,
        alignRight: true,
        width: left - 8,
      );
    }

    if (trend.length > 1) {
      final path = Path()..moveTo(x(trend.first.$1), y(trend.first.$2));
      for (final p in trend.skip(1)) {
        path.lineTo(x(p.$1), y(p.$2));
      }
      // Kept to the chart, with room for a line along its edge.
      canvas.save();
      canvas.clipRect(Rect.fromLTRB(left, top, left + w, top + h).inflate(1));
      _dashedPath(canvas, path, TokenColors.textMuted, width: 1.5);
      canvas.restore();
    }
    final stroke = Paint()
      ..color = TokenColors.chartWeight
      ..strokeWidth = 2.5
      ..strokeCap = StrokeCap.round;
    for (final (a, z) in data.lines) {
      canvas.drawLine(
        Offset(x(a.$1), y(a.$2)),
        Offset(x(z.$1), y(z.$2)),
        stroke,
      );
    }
    for (final (date, v) in data.notUsed) {
      final at = Offset(x(date), y(v.clamp(lo, hi)));
      canvas.drawCircle(at, 4, Paint()..color = TokenColors.bgBase);
      canvas.drawCircle(
        at,
        3.5,
        Paint()
          ..color = TokenColors.textMuted
          ..style = PaintingStyle.stroke
          ..strokeWidth = 1.4,
      );
    }
    for (final (date, v) in data.used) {
      final at = Offset(x(date), y(v));
      canvas.drawCircle(at, 4.5, Paint()..color = TokenColors.bgBase);
      canvas.drawCircle(at, 3.5, Paint()..color = TokenColors.accentLight);
    }
    final warning = Paint()
      ..color = TokenColors.statusWarning
      ..strokeWidth = 1.8
      ..strokeCap = StrokeCap.round
      ..style = PaintingStyle.stroke;
    if (data.toCheck case (final date, final v)) {
      canvas.drawCircle(Offset(x(date), y(v)), 8, warning);
    }
    for (final (date, v) in data.leftOut) {
      final pinned = v < lo || v > hi;
      final at = Offset(
        x(date),
        pinned ? (v > hi ? top + 5 : top + h - 5) : y(v),
      );
      canvas.drawLine(
        at + const Offset(-4, -4),
        at + const Offset(4, 4),
        warning,
      );
      canvas.drawLine(
        at + const Offset(-4, 4),
        at + const Offset(4, -4),
        warning,
      );
      if (pinned) {
        // Off the scale: say what it was beside the mark.
        final label = '${StatsFormat.weighIn(v)} $unit ${v > hi ? '↑' : '↓'}';
        final onRight = at.dx < left + w * 0.6;
        paintWorkingText(
          canvas,
          label,
          Offset(onRight ? at.dx + 9 : left, at.dy - 7),
          TokenColors.statusWarning,
          alignRight: !onRight,
          width: onRight ? null : at.dx - 9 - left,
        );
      }
    }

    paintWorkingText(
      canvas,
      _dayMonth.format(DateTime.utc(1970).add(Duration(days: first))),
      Offset(left + inset - 4, top + h + 6),
      TokenColors.textMuted,
    );
    paintWorkingText(
      canvas,
      _dayMonth.format(DateTime.utc(1970).add(Duration(days: last))),
      Offset(left, top + h + 6),
      TokenColors.textMuted,
      alignRight: true,
      width: w,
    );
  }

  @override
  bool shouldRepaint(_WeighInsPainter old) =>
      old.data != data || old.unit != unit;
}

// ---------------------------------------------------------------------------
// How it moved: the day before, what these days say, and now

/// The rows the server sends, on one scale: the figure the day before, what
/// these days say on their own and the figure now, each with its give or take
/// as a bar. A figure that looks too low or too high is set against the range
/// expected for the person, which the lines above it have just named; for any
/// other figure the range would be one more thing to explain, so it's left
/// off.
class _ScaleCard extends StatelessWidget {
  const _ScaleCard({required this.b});

  final ExplanationBmr b;

  Color _color(BmrScaleRow row) => switch (row.role) {
    BmrScaleRowRole.before => TokenColors.textMuted,
    BmrScaleRowRole.figure => TokenColors.textPrimary,
    _ => _doubted(b) ? TokenColors.statusWarning : TokenColors.accentLight,
  };

  String _text(AppLocalizations l10n, BmrScaleRow row) => row.plusMinus == null
      ? _kcal(row.value)
      : l10n.workingGiveOrTakeValue(_kcal(row.value), _kcal(row.plusMinus));

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final rows = [
      for (final row in b.scale ?? const <BmrScaleRow>[])
        if (row.value != null) row,
    ];
    final range = b.flag != null && b.bandLow != null && b.bandHigh != null;
    final heading = rows.length > 1
        ? l10n.workingScaleHeading
        : l10n.workingScaleHeadingFigure;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(heading),
          const SizedBox(height: TokenSpace.s10),
          Semantics(
            excludeSemantics: true,
            label: [for (final row in rows) '${row.label}: ${_text(l10n, row)}']
                .join('. '),
            child: SizedBox(
              height: rows.length * _ScalePainter.rowH + _ScalePainter.axisH,
              child: CustomPaint(
                size: Size.infinite,
                painter: _ScalePainter(
                  rows: [
                    for (final row in rows)
                      _ScaleLine(
                        label: row.label ?? '',
                        text: _text(l10n, row),
                        value: row.value!.toDouble(),
                        give: row.plusMinus?.toDouble(),
                        color: _color(row),
                        strong: row.role == BmrScaleRowRole.figure,
                      ),
                  ],
                  rangeLow: range ? b.bandLow!.toDouble() : null,
                  rangeHigh: range ? b.bandHigh!.toDouble() : null,
                ),
              ),
            ),
          ),
          if (range) ...[
            const SizedBox(height: TokenSpace.s8),
            _KeyRow([
              _KeyItem(
                _Mark.band,
                TokenColors.accentLight,
                l10n.workingKeyExpected(
                  _toTen(b.bandLow!),
                  _toTen(b.bandHigh!),
                ),
              ),
            ]),
          ],
          if (b.movedNote case final note?) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(note, style: _muted),
          ],
          if (b.giveOrTakeNote case final note?) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(note, style: _muted),
          ],
        ],
      ),
    );
  }
}

class _ScaleLine {
  const _ScaleLine({
    required this.label,
    required this.text,
    required this.value,
    required this.give,
    required this.color,
    required this.strong,
  });

  final String label;
  final String text;
  final double value;

  /// How far out it may be either way, or null where that isn't worked out.
  final double? give;
  final Color color;
  final bool strong;
}

class _ScalePainter extends CustomPainter {
  _ScalePainter({
    required this.rows,
    required this.rangeLow,
    required this.rangeHigh,
  });

  final List<_ScaleLine> rows;
  final double? rangeLow;
  final double? rangeHigh;

  static const rowH = 48.0;
  static const axisH = 18.0;

  @override
  void paint(Canvas canvas, Size size) {
    if (rows.isEmpty) return;
    final ends = [
      for (final r in rows) ...[
        r.value - (r.give ?? 0),
        r.value + (r.give ?? 0),
      ],
      ?rangeLow,
      ?rangeHigh,
    ];
    var lo = ends.reduce(math.min);
    var hi = ends.reduce(math.max);
    if (hi - lo < 200) {
      final mid = (hi + lo) / 2;
      lo = mid - 100;
      hi = mid + 100;
    }
    // The scale runs between round numbers, so there's a label at each end.
    final step = _niceStep((hi - lo) / 5, const [
      50,
      100,
      200,
      250,
      500,
      1000,
      2000,
      5000,
    ]);
    lo = (lo / step).floor() * step;
    hi = (hi / step).ceil() * step;
    const x0 = 6.0;
    final x1 = size.width - 6;
    double x(double v) => x0 + (v - lo) / (hi - lo) * (x1 - x0);
    final bottom = rows.length * rowH;

    for (var i = 0; i < rows.length; i++) {
      final row = rows[i];
      final y = i * rowH;
      final ink = row.strong ? TokenColors.textPrimary : TokenColors.textMuted;
      // The label gives way to the number when the two won't fit.
      final value = TextPainter(
        text: TextSpan(text: row.text, style: _rowStyle(ink, row.strong)),
        textDirection: TextDirection.ltr,
        maxLines: 1,
      )..layout();
      value.paint(canvas, Offset(x1 - value.width, y));
      paintWorkingText(
        canvas,
        row.label,
        Offset(x0, y),
        ink,
        bold: row.strong,
        width: math.max(0, x1 - x0 - value.width - 8),
      );

      // Each row is a strip of the one scale: a hairline, the range expected
      // shaded on it where it's drawn, the give or take as a bar and the
      // number as a tick. No knob to drag.
      final mid = y + 32;
      final strip = Rect.fromLTRB(x0, mid - 9, x1, mid + 9);
      if (rangeLow != null && rangeHigh != null) {
        canvas.drawRect(
          Rect.fromLTRB(x(rangeLow!), strip.top, x(rangeHigh!), strip.bottom),
          Paint()..color = TokenColors.accentLight.withValues(alpha: 0.08),
        );
      }
      canvas.drawLine(
        Offset(x0, mid),
        Offset(x1, mid),
        Paint()
          ..color = TokenColors.chartGrid
          ..strokeWidth = 1,
      );
      if (row.give != null && row.give! > 0) {
        canvas.drawRRect(
          RRect.fromLTRBR(
            x(row.value - row.give!),
            mid - 4,
            x(row.value + row.give!),
            mid + 4,
            const Radius.circular(4),
          ),
          Paint()..color = row.color.withValues(alpha: 0.32),
        );
      }
      canvas.drawRRect(
        RRect.fromRectAndRadius(
          Rect.fromCenter(
            center: Offset(x(row.value), mid),
            width: 4,
            height: 18,
          ),
          const Radius.circular(2),
        ),
        Paint()..color = row.color,
      );
    }

    final ticks = [for (var v = lo; v <= hi + step / 100; v += step) v];
    // With many, every other one is labelled.
    final every = ticks.length > 6 ? 2 : 1;
    for (var i = 0; i < ticks.length; i += every) {
      final v = ticks[i];
      final painter = TextPainter(
        text: TextSpan(
          text: _kcal(v),
          style: TokenText.caption.copyWith(
            color: TokenColors.textMuted,
            fontFeatures: const [FontFeature.tabularFigures()],
          ),
        ),
        textDirection: TextDirection.ltr,
      )..layout();
      final dx = (x(v) - painter.width / 2)
          .clamp(0.0, math.max(0.0, size.width - painter.width))
          .toDouble();
      painter.paint(canvas, Offset(dx, bottom + 2));
    }
  }

  static TextStyle _rowStyle(Color color, bool bold) =>
      TokenText.caption.copyWith(
        color: color,
        fontWeight: bold ? FontWeight.w600 : FontWeight.w400,
        fontFeatures: const [FontFeature.tabularFigures()],
      );

  @override
  bool shouldRepaint(_ScalePainter old) =>
      old.rows != rows ||
      old.rangeLow != rangeLow ||
      old.rangeHigh != rangeHigh;
}

// ---------------------------------------------------------------------------
// The figure over the last weeks

class _HistoryCard extends StatelessWidget {
  const _HistoryCard({required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final days = b.history ?? const <BmrHistoryDay>[];
    final gives = days.any((d) => d.plusMinus != null);
    final doubted = days.any((d) => d.held ?? false);
    final heading = b.historyTitle ?? '';
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(heading),
          const SizedBox(height: TokenSpace.s10),
          Semantics(
            excludeSemantics: true,
            label: l10n.workingChartLabel(heading),
            child: SizedBox(
              height: 170,
              child: CustomPaint(
                size: Size.infinite,
                painter: _HistoryPainter(b: b),
              ),
            ),
          ),
          const SizedBox(height: TokenSpace.s8),
          _KeyRow([
            _KeyItem(
              _Mark.line,
              TokenColors.chartWeight,
              l10n.workingKeyFigure,
            ),
            if (gives)
              _KeyItem(
                _Mark.band,
                TokenColors.accentLight,
                l10n.workingKeyMargin,
              ),
            if (_HistoryPainter.startShown(b))
              _KeyItem(
                _Mark.dashed,
                TokenColors.chartReference,
                // Named as the top of the sheet names it, never by two names.
                (b.priorFromProfile ?? true)
                    ? l10n.workingKeyUsual(_kcal(b.prior))
                    : l10n.workingKeyStartSet(_kcal(b.prior)),
              ),
            if (doubted)
              _KeyItem(
                _Mark.dot,
                TokenColors.statusWarning,
                (b.fromWeighIns ?? true)
                    ? l10n.workingKeyFarOut
                    : l10n.workingKeyHeld,
              ),
          ]),
          // What the line is, where it shows the figure leaving what it started
          // from: the estimate settling, not a body that changed in a fortnight.
          if (b.historyNote case final note?) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(note, style: _muted),
          ],
        ],
      ),
    );
  }
}

class _HistoryPainter extends CustomPainter {
  _HistoryPainter({required this.b});

  final ExplanationBmr b;

  static List<BmrHistoryDay> _days(ExplanationBmr b) => [
    for (final d in b.history ?? const <BmrHistoryDay>[])
      if (d.date != null && d.estimate != null) d,
  ];

  /// The figure's range over the days, give or take included.
  static (double, double)? _range(ExplanationBmr b) {
    final values = [
      for (final d in _days(b)) ...[
        d.estimate! - (d.plusMinus ?? 0),
        d.estimate! + (d.plusMinus ?? 0),
      ],
    ];
    if (values.isEmpty) return null;
    return (
      values.reduce(math.min).toDouble(),
      values.reduce(math.max).toDouble(),
    );
  }

  /// Whether the starting figure is drawn with the line: near enough to share
  /// its scale, and not under the line itself all the way along.
  static bool startShown(ExplanationBmr b) {
    final start = b.prior?.toDouble();
    final range = _range(b);
    if (start == null || range == null) return false;
    if (_days(b).every((d) => (d.estimate! - start).abs() < 10)) return false;
    final reach = math.max(300.0, range.$2 - range.$1);
    return start >= range.$1 - reach && start <= range.$2 + reach;
  }

  @override
  void paint(Canvas canvas, Size size) {
    final days = _days(b);
    final range = _range(b);
    if (days.length < 2 || range == null) return;
    final first = _dayNumber(ApiDate.parse(days.first.date!));
    final last = _dayNumber(ApiDate.parse(days.last.date!));
    final span = math.max(1, last - first);
    final start = startShown(b) ? b.prior!.toDouble() : null;
    var (lo, hi) = range;
    if (start != null) {
      lo = math.min(lo, start);
      hi = math.max(hi, start);
    }
    final step = _niceStep((hi - lo + 100) / 4, const [
      50,
      100,
      200,
      250,
      500,
      1000,
      2000,
    ]);
    lo = ((lo - step / 4) / step).floor() * step;
    hi = ((hi + step / 4) / step).ceil() * step;

    const left = 44.0;
    const right = 10.0;
    const top = 8.0;
    const bottom = 20.0;
    final w = size.width - left - right;
    final h = size.height - top - bottom;
    double x(BmrHistoryDay d) =>
        left + w * (_dayNumber(ApiDate.parse(d.date!)) - first) / span;
    double y(num v) => top + h - (v - lo) / (hi - lo) * h;

    final grid = Paint()..color = TokenColors.chartGrid;
    for (var v = lo; v <= hi + 0.1; v += step) {
      canvas.drawLine(Offset(left, y(v)), Offset(left + w, y(v)), grid);
      paintWorkingText(
        canvas,
        StatsFormat.whole(v),
        Offset(0, y(v) - 7),
        TokenColors.textMuted,
        alignRight: true,
        width: left - 6,
      );
    }
    if (start != null) {
      paintDashedLine(
        canvas,
        Offset(left, y(start)),
        Offset(left + w, y(start)),
        TokenColors.chartReference,
        dash: 3,
        gap: 5,
      );
    }

    // The give or take, as a band either side of the line, over each run of
    // days that has one. A day whose figure is flagged has none.
    final shade = Paint()
      ..color = TokenColors.accentLight.withValues(alpha: 0.14);
    for (var i = 0; i < days.length; i++) {
      if (days[i].plusMinus == null) continue;
      var end = i;
      while (end + 1 < days.length && days[end + 1].plusMinus != null) {
        end++;
      }
      final run = days.sublist(i, end + 1);
      if (run.length > 1) {
        final band = Path()
          ..moveTo(x(run.first), y(run.first.estimate! + run.first.plusMinus!));
        for (final d in run.skip(1)) {
          band.lineTo(x(d), y(d.estimate! + d.plusMinus!));
        }
        for (final d in run.reversed) {
          band.lineTo(x(d), y(d.estimate! - d.plusMinus!));
        }
        band.close();
        canvas.drawPath(band, shade);
      }
      i = end;
    }

    final line = Path()..moveTo(x(days.first), y(days.first.estimate!));
    for (final d in days.skip(1)) {
      line.lineTo(x(d), y(d.estimate!));
    }
    canvas.drawPath(
      line,
      Paint()
        ..color = TokenColors.chartWeight
        ..strokeWidth = 2.5
        ..style = PaintingStyle.stroke
        ..strokeJoin = StrokeJoin.round,
    );
    for (final d in days) {
      if (!(d.held ?? false)) continue;
      final at = Offset(x(d), y(d.estimate!));
      canvas.drawCircle(at, 4, Paint()..color = TokenColors.bgBase);
      canvas.drawCircle(at, 3, Paint()..color = TokenColors.statusWarning);
    }
    final end = Offset(x(days.last), y(days.last.estimate!));
    if (!(days.last.held ?? false)) {
      canvas.drawCircle(end, 5, Paint()..color = TokenColors.chartWeight);
    }

    paintWorkingText(
      canvas,
      _day(days.first.date),
      Offset(left, top + h + 4),
      TokenColors.textMuted,
      small: true,
    );
    paintWorkingText(
      canvas,
      _day(days.last.date),
      Offset(left, top + h + 4),
      TokenColors.textMuted,
      small: true,
      alignRight: true,
      width: w,
    );
  }

  @override
  bool shouldRepaint(_HistoryPainter old) => old.b != b;
}

// ---------------------------------------------------------------------------
// Keys

enum _Mark {
  dot,
  hollowDot,
  ring,
  cross,
  line,
  dashed,
  band,
  square,
  dashedSquare,
  faintSquare,
  dotSquare,
}

/// A chart's key: each mark with what it stands for.
class _KeyRow extends StatelessWidget {
  const _KeyRow(this.items);

  final List<_KeyItem> items;

  @override
  Widget build(BuildContext context) {
    return Wrap(
      spacing: TokenSpace.s12,
      runSpacing: TokenSpace.s4,
      children: items,
    );
  }
}

class _KeyItem extends StatelessWidget {
  const _KeyItem(this.mark, this.color, this.label);

  final _Mark mark;
  final Color color;
  final String label;

  @override
  Widget build(BuildContext context) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        SizedBox(
          width: 14,
          height: 12,
          child: CustomPaint(painter: _MarkPainter(mark, color)),
        ),
        const SizedBox(width: 6),
        Flexible(
          child: Text(
            label,
            style: workingProse(
              TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ),
        ),
      ],
    );
  }
}

class _MarkPainter extends CustomPainter {
  _MarkPainter(this.mark, this.color);

  final _Mark mark;
  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final c = size.center(Offset.zero);
    final stroke = Paint()
      ..color = color
      ..strokeWidth = 1.6
      ..strokeCap = StrokeCap.round
      ..style = PaintingStyle.stroke;
    final square = RRect.fromRectAndRadius(
      Rect.fromCenter(center: c, width: 11, height: 11),
      const Radius.circular(3),
    );
    switch (mark) {
      case _Mark.dot:
        canvas.drawCircle(c, 3.5, Paint()..color = color);
      case _Mark.hollowDot:
        canvas.drawCircle(c, 3.5, stroke..strokeWidth = 1.4);
      case _Mark.ring:
        canvas.drawCircle(c, 5, stroke);
      case _Mark.cross:
        canvas.drawLine(
          c + const Offset(-4, -4),
          c + const Offset(4, 4),
          stroke,
        );
        canvas.drawLine(
          c + const Offset(-4, 4),
          c + const Offset(4, -4),
          stroke,
        );
      case _Mark.line:
        canvas.drawLine(
          Offset(0, c.dy),
          Offset(size.width, c.dy),
          stroke..strokeWidth = 2.5,
        );
      case _Mark.dashed:
        paintDashedLine(
          canvas,
          Offset(0, c.dy),
          Offset(size.width, c.dy),
          color,
          dash: 4,
          gap: 3,
          width: 1.5,
        );
      case _Mark.band:
        canvas.drawRRect(
          RRect.fromRectAndRadius(Offset.zero & size, const Radius.circular(3)),
          Paint()..color = color.withValues(alpha: 0.22),
        );
      case _Mark.square:
        canvas.drawRRect(square, Paint()..color = color.withValues(alpha: 0.3));
      case _Mark.dashedSquare:
        _dashedPath(
          canvas,
          Path()..addRRect(square),
          color,
          width: 1.5,
          dash: 3,
          gap: 3,
        );
      case _Mark.faintSquare:
        _dashedPath(
          canvas,
          Path()..addRRect(square),
          color.withValues(alpha: 0.35),
          width: 1.5,
          dash: 3,
          gap: 3,
        );
      case _Mark.dotSquare:
        canvas.drawCircle(
          c,
          1.8,
          Paint()..color = color.withValues(alpha: 0.6),
        );
    }
  }

  @override
  bool shouldRepaint(_MarkPainter old) =>
      old.mark != mark || old.color != color;
}

// ---------------------------------------------------------------------------
// Drawing helpers

/// The smallest of [steps] that's at least [raw]: a round gap between a
/// chart's grid lines.
double _niceStep(double raw, List<double> steps) =>
    steps.firstWhere((s) => s >= raw, orElse: () => steps.last);

void paintWorkingText(
  Canvas canvas,
  String text,
  Offset at,
  Color color, {
  bool bold = false,
  bool small = false,
  bool alignRight = false,
  double? width,
  double? maxWidth,
}) {
  final style =
      (small ? TokenText.caption.copyWith(fontSize: 11) : TokenText.caption)
          .copyWith(
            color: color,
            fontWeight: bold ? FontWeight.w600 : FontWeight.w400,
            fontFeatures: const [FontFeature.tabularFigures()],
          );
  final painter = TextPainter(
    text: TextSpan(text: text, style: style),
    textDirection: TextDirection.ltr,
    textAlign: alignRight ? TextAlign.right : TextAlign.left,
    maxLines: 1,
    ellipsis: '…',
  )..layout(maxWidth: maxWidth ?? width ?? double.infinity);
  if (maxWidth != null && painter.width > maxWidth) return;
  final dx = alignRight && width != null
      ? at.dx + width - painter.width
      : at.dx;
  painter.paint(canvas, Offset(dx, at.dy));
}

void paintDashedLine(
  Canvas canvas,
  Offset a,
  Offset b,
  Color color, {
  double dash = 3,
  double gap = 4,
  double width = 1,
}) {
  final paint = Paint()
    ..color = color
    ..strokeWidth = width;
  final total = (b - a).distance;
  if (total == 0) return;
  final dir = (b - a) / total;
  for (var d = 0.0; d < total; d += dash + gap) {
    canvas.drawLine(a + dir * d, a + dir * math.min(total, d + dash), paint);
  }
}

void _dashedPath(
  Canvas canvas,
  Path path,
  Color color, {
  double width = 1.5,
  double dash = 4,
  double gap = 4,
}) {
  final paint = Paint()
    ..color = color
    ..strokeWidth = width
    ..style = PaintingStyle.stroke;
  for (final metric in path.computeMetrics()) {
    for (var d = 0.0; d < metric.length; d += dash + gap) {
      canvas.drawPath(
        metric.extractPath(d, math.min(metric.length, d + dash)),
        paint,
      );
    }
  }
}
