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

part 'bmr_working_equation.dart';
part 'bmr_working_days.dart';
part 'bmr_working_weigh_ins.dart';
part 'bmr_working_scale.dart';
part 'bmr_working_history.dart';
part 'bmr_working_keys.dart';
part 'bmr_working_drawing.dart';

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
