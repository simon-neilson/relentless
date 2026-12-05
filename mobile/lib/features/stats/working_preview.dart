import 'dart:convert';
import 'dart:math' as math;

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart' show DateFormat;
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/section_label.dart';
import '../../ui/segmented.dart';
import 'bmr_working.dart';
import 'show_working.dart';
import 'stats_format.dart';

/// One setting change to preview (FR-ENG-02).
///
/// [name] is the setting in plain words; [fromCoach] says the coach
/// suggested it (FR-TRD-10).
typedef SettingChange = ({
  String key,
  String name,
  Object? value,
  Object? current,
  bool fromCoach,
});

/// How far back the preview draws past days.
enum PreviewRange {
  weeks4('last:28'),
  months3('last:91'),
  year1('last:365'),
  all('all');

  const PreviewRange(this.window);

  final String window;
}

typedef PreviewQuery = ({
  String figure,
  String? date,
  String key,
  String value,
  String window,
});

final figurePreviewProvider = FutureProvider.autoDispose
    .family<PreviewResponse, PreviewQuery>(
      (ref, q) => ref
          .watch(apiProvider)
          .calculations
          .postCalcProfilesPreview(
            body: PreviewRequest(
              changes: {q.key: jsonDecode(q.value)},
              window: q.window,
              figure: q.figure,
              date: q.date,
            ),
          ),
      retry: (_, _) => null,
    );

/// Opens the settings preview for a change to a figure's settings, full
/// screen. Pops with true once the change is applied.
Future<bool?> openWorkingPreview(
  BuildContext context, {
  required String figure,
  String? date,
  required SettingChange change,
}) {
  return Navigator.of(context, rootNavigator: true).push<bool>(
    MaterialPageRoute(
      fullscreenDialog: true,
      builder: (_) =>
          WorkingPreviewScreen(figure: figure, date: date, change: change),
    ),
  );
}

/// A setting's value in plain words: days, a percentage, on or off.
String settingValueText(AppLocalizations l10n, String key, Object? value) {
  if (value == null) return l10n.workingSettingUnset;
  if (value is bool) {
    return value ? l10n.workingSettingOn : l10n.workingSettingOff;
  }
  if (value is num) {
    if (key.endsWith('Days')) return l10n.workingNDays(value.round());
    if (const {
      'bmr.smoothingBeta',
      'bmr.minCoverage',
      'bmr.weightEstimated',
      'bmr.weightReconstructed',
      'trend.weightAlpha',
    }.contains(key)) {
      return StatsFormat.percent(value);
    }
    final text = value is int || value == value.roundToDouble()
        ? StatsFormat.whole(value)
        : value.toString();
    // Settings held in kcal say so: a bare 40 beside "changes in a typical
    // week" is a number of nothing.
    if (const {
      'bmr.kcalPerKg',
      'bmr.startKcal',
      'bmr.driftPerWeek',
      'backfill.maxDailyBalance',
    }.contains(key)) {
      return l10n.workingSettingKcal(text);
    }
    // Settings held as a percentage already, such as how far a weigh-in swings.
    return key.endsWith('Pct') ? '$text%' : text;
  }
  return value.toString();
}

/// The settings preview (FR-ENG-02): the figure today now and with the
/// change, the past days recalculated, what moves, and Apply. A change applies
/// to every past day (SPEC D44).
class WorkingPreviewScreen extends ConsumerStatefulWidget {
  const WorkingPreviewScreen({
    super.key,
    required this.figure,
    required this.change,
    this.date,
  });

  final String figure;
  final String? date;
  final SettingChange change;

  @override
  ConsumerState<WorkingPreviewScreen> createState() =>
      _WorkingPreviewScreenState();
}

class _WorkingPreviewScreenState extends ConsumerState<WorkingPreviewScreen> {
  PreviewRange _range = PreviewRange.weeks4;
  bool _applying = false;
  String? _error;

  PreviewQuery get _query => (
    figure: widget.figure,
    date: widget.date,
    key: widget.change.key,
    value: jsonEncode(widget.change.value),
    window: _range.window,
  );

  Future<void> _apply() async {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _applying = true;
      _error = null;
    });
    try {
      await ref
          .read(apiProvider)
          .calculations
          .postCalcProfiles(
            body: SaveRequest(
              changes: {widget.change.key: widget.change.value},
            ),
          );
      ref.invalidate(explanationProvider);
      if (mounted) Navigator.of(context).pop(true);
    } catch (e) {
      if (mounted) {
        setState(() {
          _applying = false;
          _error = ApiProblem.from(e).message(l10n);
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final c = widget.change;
    final preview = ref.watch(figurePreviewProvider(_query));
    return Scaffold(
      backgroundColor: TokenColors.bgBase,
      appBar: AppBar(
        backgroundColor: TokenColors.bgBase,
        leading: IconButton(
          tooltip: l10n.close,
          icon: const Icon(LucideIcons.x),
          onPressed: () => Navigator.of(context).pop(false),
        ),
        title: SectionLabel(l10n.workingPreviewTitle),
        centerTitle: false,
      ),
      body: ListView(
        padding: EdgeInsets.fromLTRB(
          TokenLayout.screenPaddingX,
          TokenSpace.s4,
          TokenLayout.screenPaddingX,
          TokenSpace.s24,
        ).clearSystemBar(context),
        children: [
          Text(c.name, style: TokenText.displayL.copyWith(fontSize: 22)),
          const SizedBox(height: TokenSpace.s4),
          Text(
            [
              '${settingValueText(l10n, c.key, c.current)} → '
                  '${settingValueText(l10n, c.key, c.value)}',
              if (c.fromCoach) l10n.workingPreviewFromCoach,
            ].join(' · '),
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s14),
          ...switch (preview) {
            AsyncData(:final value) when value.figure != null => _cards(
              l10n,
              value.figure!,
            ),
            AsyncError(:final error) => [
              ErrorMessage(ApiProblem.from(error).message(l10n)),
              TextButton(
                onPressed: () => ref.invalidate(figurePreviewProvider(_query)),
                child: Text(l10n.tryAgain),
              ),
            ],
            _ => [
              const Padding(
                padding: EdgeInsets.all(TokenSpace.s24),
                child: Center(child: CircularProgressIndicator()),
              ),
            ],
          },
        ],
      ),
      bottomNavigationBar: BottomActionBar(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            if (_error != null) ...[
              ErrorMessage(_error!),
              const SizedBox(height: TokenSpace.s8),
            ],
            GradientButton(
              label: l10n.workingPreviewApply,
              busy: _applying,
              onPressed: preview.hasValue ? _apply : null,
            ),
            const SizedBox(height: TokenSpace.s8),
            Text(
              l10n.workingPreviewSwitchBack,
              textAlign: TextAlign.center,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ),
      ),
    );
  }

  List<Widget> _cards(AppLocalizations l10n, PreviewResponseFigure f) {
    final unit = f.unit == 'kcal' ? l10n.workingPerDay : (f.unit ?? '');
    final now = f.now;
    final next = f.proposed;
    // From the two figures as they're shown, so the three numbers add up.
    final leftChange = f.figure == 'bmr.estimate' && now != null && next != null
        ? next.round() - now.round()
        : null;
    return [
      _todayCard(l10n, f, unit, leftChange),
      const SizedBox(height: TokenLayout.cardGap),
      _pastDaysCard(l10n, f),
      const SizedBox(height: TokenLayout.cardGap),
      _movesCard(l10n, f),
    ];
  }

  /// Today's figure now and with the change, and what it does to what's left.
  Widget _todayCard(
    AppLocalizations l10n,
    PreviewResponseFigure f,
    String unit,
    int? leftChange,
  ) {
    final now = f.now;
    final next = f.proposed;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.workingPreviewToday),
          const SizedBox(height: TokenSpace.s10),
          Row(
            children: [
              Expanded(
                child: _FigureTile(
                  label: l10n.workingPreviewNow,
                  value: StatsFormat.whole(now),
                  unit: unit,
                ),
              ),
              const SizedBox(width: TokenSpace.s10),
              Expanded(
                child: _FigureTile(
                  label: l10n.workingPreviewWith,
                  value: StatsFormat.whole(next),
                  unit: unit,
                  highlight: true,
                ),
              ),
            ],
          ),
          if (f.workingProposed?.bmr?.equation case final equation?
              when equation.resting != null) ...[
            const SizedBox(height: TokenSpace.s10),
            Text(
              _equation(l10n, equation),
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ],
          if (leftChange != null && leftChange.abs() >= 1) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              leftChange > 0
                  ? l10n.workingPreviewLeftMore(StatsFormat.whole(leftChange))
                  : l10n.workingPreviewLeftLess(StatsFormat.whole(-leftChange)),
              style: TokenText.bodyS,
            ),
          ],
        ],
      ),
    );
  }

  /// The past days with the change and without.
  Widget _pastDaysCard(AppLocalizations l10n, PreviewResponseFigure f) =>
      GlassCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            SectionLabel(l10n.workingPreviewPastDays),
            const SizedBox(height: TokenSpace.s4),
            Text(
              l10n.workingPreviewPastDaysCaption,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
            const SizedBox(height: TokenSpace.s10),
            Segmented<PreviewRange>(
              semanticLabel: l10n.workingPreviewPastDays,
              segments: [
                (PreviewRange.weeks4, l10n.workingRange4Weeks),
                (PreviewRange.months3, l10n.workingRange3Months),
                (PreviewRange.year1, l10n.workingRange1Year),
                (PreviewRange.all, l10n.workingRangeAll),
              ],
              selected: _range,
              onSelected: (r) => setState(() => _range = r),
            ),
            const SizedBox(height: TokenSpace.s12),
            Semantics(
              label: l10n.workingPreviewChartLabel,
              child: SizedBox(
                height: 170,
                width: double.infinity,
                child: CustomPaint(painter: _PastDaysPainter(f.days)),
              ),
            ),
            const SizedBox(height: TokenSpace.s8),
            Wrap(
              spacing: TokenSpace.s14,
              children: [
                _Key(
                  colour: TokenColors.chartBmr,
                  label: l10n.workingPreviewNow,
                ),
                _Key(
                  colour: TokenColors.accentLight,
                  label: l10n.workingPreviewWith,
                  dashed: true,
                ),
              ],
            ),
          ],
        ),
      );

  /// The settings that move, from now to with the change.
  Widget _movesCard(AppLocalizations l10n, PreviewResponseFigure f) =>
      GlassCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            SectionLabel(l10n.workingPreviewMoves),
            const SizedBox(height: TokenSpace.s8),
            for (final m in f.moves)
              if (_moveLabel(l10n, m.key) != null)
                _MoveRow(
                  label: _moveLabel(l10n, m.key)!,
                  now: _moveValue(l10n, m, m.now),
                  next: _moveValue(l10n, m, m.proposed),
                ),
          ],
        ),
      );

  /// The equation redone with the change, as the sheet words it: the days it's
  /// an average of, and resting named for those days so it isn't taken for
  /// the figure above.
  String _equation(AppLocalizations l10n, BmrEquation e) =>
      l10n.workingPreviewEquation(
        e.heading ?? '',
        StatsFormat.whole(e.eaten),
        e.restingLabel ?? l10n.workingTermResting,
        StatsFormat.whole(e.resting),
        StatsFormat.whole(e.active),
        StatsFormat.change(e.weightChange, places: 0),
      );

  String? _moveLabel(AppLocalizations l10n, String? key) => switch (key) {
    'average' => l10n.workingMoveAverage,
    'swing' => l10n.workingMoveSwing,
    'flagged' => l10n.workingMoveFlagged,
    'balance' => l10n.workingMoveBalance,
    'onBudget' => l10n.workingMoveOnBudget,
    _ => null,
  };

  String _moveValue(AppLocalizations l10n, PreviewMove m, num? v) {
    if (v == null) return StatsFormat.missing;
    if (m.unit == 'days') return l10n.workingNDays(v.round());
    if (m.key == 'balance') return '${StatsFormat.change(v, places: 0)} kcal';
    return '${StatsFormat.whole(v)} ${m.unit ?? ''}'.trim();
  }
}

class _FigureTile extends StatelessWidget {
  const _FigureTile({
    required this.label,
    required this.value,
    required this.unit,
    this.highlight = false,
  });

  final String label;
  final String value;
  final String unit;
  final bool highlight;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(TokenSpace.s12),
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        border: Border.all(
          color: highlight
              ? TokenColors.accentLight.withValues(alpha: 0.6)
              : TokenColors.borderGlass,
        ),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            label,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s4),
          Text(
            value,
            style: TokenText.title.copyWith(
              fontFeatures: const [FontFeature.tabularFigures()],
            ),
          ),
          Text(
            unit,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }
}

class _MoveRow extends StatelessWidget {
  const _MoveRow({required this.label, required this.now, required this.next});

  final String label;
  final String now;
  final String next;

  @override
  Widget build(BuildContext context) {
    const figures = [FontFeature.tabularFigures()];
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
      child: Row(
        children: [
          Expanded(child: Text(label, style: TokenText.bodyS)),
          Text(
            now,
            style: TokenText.bodyS.copyWith(
              color: TokenColors.textMuted,
              fontFeatures: figures,
            ),
          ),
          const Padding(
            padding: EdgeInsets.symmetric(horizontal: TokenSpace.s8),
            child: Icon(
              LucideIcons.arrowRight,
              size: 14,
              color: TokenColors.textMuted,
            ),
          ),
          Text(
            next,
            style: TokenText.bodyS.copyWith(
              fontWeight: FontWeight.w600,
              fontFeatures: figures,
            ),
          ),
        ],
      ),
    );
  }
}

class _Key extends StatelessWidget {
  const _Key({required this.colour, required this.label, this.dashed = false});

  final Color colour;
  final String label;
  final bool dashed;

  @override
  Widget build(BuildContext context) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        SizedBox(
          width: 18,
          height: 10,
          child: CustomPaint(painter: _KeyPainter(colour, dashed)),
        ),
        const SizedBox(width: TokenSpace.s8),
        Text(
          label,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
      ],
    );
  }
}

class _KeyPainter extends CustomPainter {
  _KeyPainter(this.colour, this.dashed);

  final Color colour;
  final bool dashed;

  @override
  void paint(Canvas canvas, Size size) {
    final y = size.height / 2;
    final paint = Paint()
      ..color = colour
      ..strokeWidth = 2.5;
    if (!dashed) {
      canvas.drawLine(Offset(0, y), Offset(size.width, y), paint);
      return;
    }
    for (var x = 0.0; x < size.width; x += 10) {
      canvas.drawLine(
        Offset(x, y),
        Offset(math.min(size.width, x + 6), y),
        paint,
      );
    }
  }

  @override
  bool shouldRepaint(_KeyPainter old) => false;
}

/// The figure on each past day, now (solid) and with the change (dashed).
class _PastDaysPainter extends CustomPainter {
  _PastDaysPainter(this.days);

  final List<FigurePreviewDay> days;

  static const _left = 44.0;

  @override
  void paint(Canvas canvas, Size size) {
    final points = days.where((d) => d.date != null).toList();
    final values = [
      for (final d in points) ...[
        if (d.now != null) d.now!.toDouble(),
        if (d.proposed != null) d.proposed!.toDouble(),
      ],
    ];
    if (points.length < 2 || values.isEmpty) return;
    final first = ApiDate.parse(points.first.date!);
    final last = ApiDate.parse(points.last.date!);
    final span = math.max(1, last.difference(first).inDays);
    final rawLo = values.reduce(math.min);
    final rawHi = values.reduce(math.max);
    final step = _step(rawHi - rawLo);
    final lo = (rawLo / step).floor() * step;
    var hi = (rawHi / step).ceil() * step;
    if (hi == lo) hi = lo + step;

    const left = _left;
    const top = 6.0;
    const bottom = 20.0;
    final w = size.width - left - 4;
    final h = size.height - top - bottom;
    double x(DateTime d) => left + w * d.difference(first).inDays / span;
    double y(double v) => top + h - (v - lo) / (hi - lo) * h;

    _paintGrid(canvas, lo, hi, step, w, y);
    _paintFlagged(canvas, points, top + h - 2, x);
    canvas.drawPath(
      _line(points, (d) => d.now, x, y),
      Paint()
        ..color = TokenColors.chartBmr
        ..strokeWidth = 2
        ..style = PaintingStyle.stroke
        ..strokeJoin = StrokeJoin.round,
    );
    final proposed = Paint()
      ..color = TokenColors.accentLight
      ..strokeWidth = 2.5
      ..style = PaintingStyle.stroke;
    final withChange = _line(points, (d) => d.proposed, x, y);
    for (final metric in withChange.computeMetrics()) {
      for (var d = 0.0; d < metric.length; d += 10) {
        canvas.drawPath(
          metric.extractPath(d, math.min(metric.length, d + 6)),
          proposed,
        );
      }
    }
    final dayLabel = DateFormat(span > 400 ? 'MMM yyyy' : 'd MMM', 'en_AU');
    paintWorkingText(
      canvas,
      dayLabel.format(first),
      Offset(left, top + h + 6),
      TokenColors.textMuted,
      small: true,
    );
    paintWorkingText(
      canvas,
      dayLabel.format(last),
      Offset(left, top + h + 6),
      TokenColors.textMuted,
      small: true,
      alignRight: true,
      width: w,
    );
  }

  /// The grid and its figures.
  static void _paintGrid(
    Canvas canvas,
    double lo,
    double hi,
    double step,
    double w,
    double Function(double) y,
  ) {
    const left = _left;
    final grid = Paint()..color = TokenColors.chartGrid;
    for (var v = lo; v <= hi + 0.01; v += step) {
      canvas.drawLine(Offset(left, y(v)), Offset(left + w, y(v)), grid);
      paintWorkingText(
        canvas,
        StatsFormat.whole(v),
        Offset(0, y(v) - 7),
        TokenColors.textMuted,
        small: true,
        alignRight: true,
        width: left - 6,
      );
    }
  }

  /// A warning dot under each day whose figure with the change is flagged.
  static void _paintFlagged(
    Canvas canvas,
    List<FigurePreviewDay> points,
    double dotY,
    double Function(DateTime) x,
  ) {
    for (final d in points) {
      if (d.flaggedProposed) {
        final at = x(ApiDate.parse(d.date!));
        canvas.drawCircle(
          Offset(at, dotY),
          1.8,
          Paint()..color = TokenColors.statusWarning,
        );
      }
    }
  }

  /// One of the figures day by day, broken where a day has none.
  static Path _line(
    List<FigurePreviewDay> points,
    num? Function(FigurePreviewDay) pick,
    double Function(DateTime) x,
    double Function(double) y,
  ) {
    final path = Path();
    var started = false;
    for (final d in points) {
      final v = pick(d);
      if (v == null) {
        started = false;
        continue;
      }
      final p = Offset(x(ApiDate.parse(d.date!)), y(v.toDouble()));
      if (started) {
        path.lineTo(p.dx, p.dy);
      } else {
        path.moveTo(p.dx, p.dy);
        started = true;
      }
    }
    return path;
  }

  static double _step(double range) {
    for (final s in const [
      0.5,
      1.0,
      2.0,
      5.0,
      10.0,
      25.0,
      50.0,
      100.0,
      200.0,
      250.0,
      500.0,
      1000.0,
    ]) {
      if (range / s <= 4) return s;
    }
    return 2000;
  }

  @override
  bool shouldRepaint(_PastDaysPainter old) => old.days != days;
}
