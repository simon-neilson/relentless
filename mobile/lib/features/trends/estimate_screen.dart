import 'dart:math' as math;

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart' hide TextDirection;
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/metric_tile.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../stats/show_working.dart';
import 'trends_data.dart';
import 'trends_screen.dart';

/// An estimate worked out from measurements, such as visceral fat (FR-MEAS-06
/// to FR-MEAS-08): the latest value with its likely range, the chart with the
/// range as a band and the reference lines, what moved it, and where the
/// equation comes from. With no estimate yet, what it needs.
///
/// Always labelled as an estimate: it's never a measurement (FR-MEAS-03).
class EstimateScreen extends ConsumerWidget {
  const EstimateScreen({super.key, required this.estimateKey});

  /// The equation's key, such as `visceralFat`.
  final String estimateKey;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final window = ref.watch(trendRangeProvider).window;
    final query = (key: estimateKey, window: window);
    final estimate = ref.watch(estimateProvider(query));
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          backgroundColor: Colors.transparent,
          title: Text(
            estimate.value?.equation?.label ?? '',
            style: TokenText.title,
          ),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: switch (estimate) {
            AsyncData(:final value) => _content(context, l10n, value),
            AsyncError(:final error) => [
              ErrorMessage(ApiProblem.from(error).message(l10n)),
              TextButton(
                onPressed: () => ref.invalidate(estimateProvider(query)),
                child: Text(l10n.tryAgain),
              ),
            ],
            _ => [const Center(child: CircularProgressIndicator())],
          },
        ),
      ),
    );
  }

  List<Widget> _content(
    BuildContext context,
    AppLocalizations l10n,
    EstimateResponse e,
  ) {
    final equation = e.equation!;
    final latest = e.latest;
    final decimals = (equation.decimals ?? 0).toInt();
    final points = e.points ?? const <EstimatePoint>[];
    return [
      const _EstimatedBadge(),
      const SizedBox(height: TokenSpace.s8),
      if (latest?.value case final value?)
        ..._latest(context, l10n, equation, latest!, value)
      else
        _Needs(equation: equation, needs: e.needs),
      const SizedBox(height: TokenSpace.s8),
      const PeriodPicker(),
      const SizedBox(height: TokenLayout.cardGap),
      if (points.isNotEmpty) ...[
        _chart(l10n, e, equation, points, decimals),
        const SizedBox(height: TokenLayout.cardGap),
      ],
      if (e.change != null || e.companion?.latest != null) ...[
        _tiles(l10n, e, decimals),
        const SizedBox(height: TokenLayout.cardGap),
      ],
      ..._explained(e, equation, decimals),
      _sourceCard(l10n, equation),
    ];
  }

  /// What may be muscle, what drove the change and how sure it is.
  List<Widget> _explained(
    EstimateResponse e,
    EstimateEquation equation,
    int decimals,
  ) {
    final latest = e.latest;
    return [
      if (e.mayBeMuscle ?? false) ...[
        _MuscleCard(equation: equation, change: e.change),
        const SizedBox(height: TokenLayout.cardGap),
      ],
      if (e.change case final change?
          when (change.drivers ?? []).isNotEmpty) ...[
        _Drivers(change: change, decimals: decimals),
        const SizedBox(height: TokenLayout.cardGap),
      ],
      if (latest?.low != null && latest?.high != null) ...[
        _HowSure(equation: equation, latest: latest!, decimals: decimals),
        const SizedBox(height: TokenLayout.cardGap),
      ],
    ];
  }

  /// Where the equation comes from, who it was made for, and that it isn't
  /// a scan.
  Widget _sourceCard(AppLocalizations l10n, EstimateEquation equation) =>
      GlassCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            SectionLabel(l10n.estimateSourceTitle),
            const SizedBox(height: TokenSpace.s8),
            Text(equation.about ?? '', style: TokenText.bodyS),
            const SizedBox(height: TokenSpace.s8),
            Text(
              [
                equation.source,
                equation.sourceNote,
              ].whereType<String>().join('. '),
              style: TokenText.bodyS,
            ),
            if (equation.population case final population?) ...[
              const SizedBox(height: TokenSpace.s4),
              Text(
                population,
                style: TokenText.caption.copyWith(color: TokenColors.textMuted),
              ),
            ],
            const SizedBox(height: TokenSpace.s4),
            Text(
              l10n.estimateNotAScan,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ),
      );

  /// The latest estimate: its value and likely range, what it came from, any
  /// cautions and Show the working.
  List<Widget> _latest(
    BuildContext context,
    AppLocalizations l10n,
    EstimateEquation equation,
    EstimateResponseLatest latest,
    num value,
  ) {
    final unit = equation.unit ?? '';
    final decimals = (equation.decimals ?? 0).toInt();
    String fmt(num? v) => v == null ? '–' : _number(v, decimals);
    return [
      Text.rich(
        TextSpan(
          children: [
            TextSpan(text: fmt(value), style: TokenText.displayL),
            TextSpan(
              text: ' ${_unit(unit)}',
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
            if (latest.low != null && latest.high != null)
              TextSpan(
                text:
                    '   ${l10n.estimateLikely(fmt(latest.low), fmt(latest.high))}',
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
          ],
        ),
      ),
      const SizedBox(height: TokenSpace.s4),
      Text(
        l10n.estimateFrom(
          _inputNames(latest.terms ?? const []),
          _date(latest.date),
        ),
        style: TokenText.caption.copyWith(color: TokenColors.textMuted),
      ),
      for (final caution in latest.cautions ?? const <String>[])
        _Warning(text: _caution(l10n, caution)),
      Align(
        alignment: Alignment.centerLeft,
        child: TextButton.icon(
          onPressed: () => showWorking(
            context,
            workingFor(
              equation.metric!,
              on: DateTime.tryParse(latest.date ?? ''),
            ),
          ),
          icon: const Icon(LucideIcons.info, size: 16),
          label: Text(l10n.workingTitle),
        ),
      ),
    ];
  }

  /// The chart of the window's estimates, with its legend.
  Widget _chart(
    AppLocalizations l10n,
    EstimateResponse e,
    EstimateEquation equation,
    List<EstimatePoint> points,
    int decimals,
  ) {
    return GlassCard(
      padding: const EdgeInsets.fromLTRB(
        TokenSpace.s12,
        TokenSpace.s16,
        TokenSpace.s16,
        TokenSpace.s12,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Semantics(
            label: '${equation.label}, ${points.length} estimates',
            child: SizedBox(
              height: 220,
              child: CustomPaint(
                size: Size.infinite,
                painter: EstimateChartPainter(
                  points: points,
                  scans: e.scans ?? const [],
                  lines: equation.lines ?? const [],
                  decimals: decimals,
                ),
              ),
            ),
          ),
          const SizedBox(height: TokenSpace.s8),
          Wrap(
            spacing: TokenSpace.s12,
            runSpacing: TokenSpace.s4,
            children: [
              _Legend(
                sample: Container(
                  width: 16,
                  height: 3,
                  color: TokenColors.accentLight,
                ),
                label: l10n.estimatedBadge,
              ),
              if (points.any((p) => p.low != null))
                _Legend(
                  sample: Container(
                    width: 16,
                    height: 10,
                    color: TokenColors.entryEstimated.withValues(alpha: 0.25),
                  ),
                  label: l10n.estimateLegendRange,
                ),
              if ((e.scans ?? const []).isNotEmpty)
                _Legend(
                  sample: Transform.rotate(
                    angle: math.pi / 4,
                    child: Container(
                      width: 8,
                      height: 8,
                      decoration: BoxDecoration(
                        border: Border.all(
                          color: TokenColors.textPrimary,
                          width: 1.5,
                        ),
                      ),
                    ),
                  ),
                  label: l10n.estimateLegendScan,
                ),
            ],
          ),
        ],
      ),
    );
  }

  /// The change over the window beside the companion figure.
  Widget _tiles(AppLocalizations l10n, EstimateResponse e, int decimals) {
    final unit = e.equation?.unit ?? '';
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if (e.change case final change?)
          Expanded(
            child: MetricTile(
              label: l10n.estimateSince(_date(change.from)),
              value: _signed(change.change ?? 0, decimals),
              unit: _unit(unit),
              note: _mostly(l10n, change),
            ),
          ),
        if (e.change != null && e.companion?.latest != null)
          const SizedBox(width: TokenSpace.s10),
        if (e.companion case EstimateResponseCompanion(:final latest?)
            when latest.value != null)
          Expanded(
            child: MetricTile(
              label: e.companion!.label ?? '',
              value: _number(
                latest.value!,
                (e.companion!.decimals ?? 2).toInt(),
              ),
              note: (e.companion!.lines ?? const []).isEmpty
                  ? null
                  : l10n.estimateLineAt(
                      _number(e.companion!.lines!.first.value ?? 0, 1),
                    ),
            ),
          ),
      ],
    );
  }

  String _mostly(AppLocalizations l10n, EstimateResponseChange change) {
    final drivers = [...?change.drivers]
      ..sort(
        (a, b) =>
            (b.contribution ?? 0).abs().compareTo((a.contribution ?? 0).abs()),
      );
    if (drivers.isEmpty) return '';
    final top = drivers.first;
    return l10n.estimateMostly(
      (top.label ?? '').toLowerCase(),
      '${_signed(top.inputChange ?? 0, 1)} ${top.unit ?? ''}'.trim(),
    );
  }
}

/// The dashed "Estimated" badge (DESIGN.md §1, entry classes): an estimate
/// reads as softer than a measurement.
class _EstimatedBadge extends StatelessWidget {
  const _EstimatedBadge();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Align(
      alignment: Alignment.centerLeft,
      child: CustomPaint(
        painter: const _DashedPill(),
        child: Padding(
          padding: const EdgeInsets.symmetric(
            horizontal: TokenSpace.s10,
            vertical: TokenSpace.s4,
          ),
          child: Text(
            l10n.estimatedBadge,
            style: TokenText.caption.copyWith(
              color: TokenColors.entryEstimated,
              fontWeight: FontWeight.w600,
            ),
          ),
        ),
      ),
    );
  }
}

class _DashedPill extends CustomPainter {
  const _DashedPill();

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = TokenColors.entryEstimated
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.5;
    final path = Path()
      ..addRRect(
        RRect.fromRectAndRadius(
          Offset.zero & size,
          Radius.circular(size.height / 2),
        ),
      );
    for (final metric in path.computeMetrics()) {
      var d = 0.0;
      while (d < metric.length) {
        canvas.drawPath(metric.extractPath(d, d + 3), paint);
        d += 6;
      }
    }
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

class _Legend extends StatelessWidget {
  const _Legend({required this.sample, required this.label});

  final Widget sample;
  final String label;

  @override
  Widget build(BuildContext context) => Row(
    mainAxisSize: MainAxisSize.min,
    children: [
      sample,
      const SizedBox(width: TokenSpace.s8),
      Text(
        label,
        style: TokenText.caption.copyWith(color: TokenColors.textMuted),
      ),
    ],
  );
}

class _Warning extends StatelessWidget {
  const _Warning({required this.text});

  final String text;

  @override
  Widget build(BuildContext context) => Padding(
    padding: const EdgeInsets.only(top: TokenSpace.s8),
    child: Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Icon(
          LucideIcons.triangleAlert,
          size: 16,
          color: TokenColors.statusWarning,
        ),
        const SizedBox(width: TokenSpace.s8),
        Expanded(
          child: Text(
            text,
            style: TokenText.caption.copyWith(color: TokenColors.statusWarning),
          ),
        ),
      ],
    ),
  );
}

/// The input that stands for fat under the skin grew while the weight trend
/// held or fell, so part of a fall may be muscle (FR-MEAS-07).
class _MuscleCard extends StatelessWidget {
  const _MuscleCard({required this.equation, required this.change});

  final EstimateEquation equation;
  final EstimateResponseChange? change;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final grew = [...?change?.drivers]
        .where((d) => (d.inputChange ?? 0) > 0 && (d.contribution ?? 0) < 0);
    final input = grew.isEmpty ? '' : (grew.first.label ?? '').toLowerCase();
    return Container(
      padding: const EdgeInsets.all(TokenSpace.s14),
      decoration: BoxDecoration(
        color: TokenColors.statusWarning.withValues(alpha: 0.08),
        borderRadius: BorderRadius.circular(TokenRadius.card),
        border: Border.all(
          color: TokenColors.statusWarning.withValues(alpha: 0.5),
        ),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Icon(
            LucideIcons.triangleAlert,
            size: 18,
            color: TokenColors.statusWarning,
          ),
          const SizedBox(width: TokenSpace.s10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  l10n.estimateMuscleTitle,
                  style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
                ),
                const SizedBox(height: TokenSpace.s4),
                Text(
                  l10n.estimateMuscleBody(
                    input,
                    (equation.label ?? '').toLowerCase(),
                  ),
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

/// What moved the estimate between the window's first and last estimate,
/// one bar per input.
class _Drivers extends StatelessWidget {
  const _Drivers({required this.change, required this.decimals});

  final EstimateResponseChange change;
  final int decimals;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final drivers = change.drivers ?? const <EstimateDriver>[];
    final biggest = drivers.fold<double>(
      0,
      (m, d) => math.max(m, (d.contribution ?? 0).abs().toDouble()),
    );
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.estimateDriversTitle(_date(change.from))),
          const SizedBox(height: TokenSpace.s8),
          for (final d in drivers)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
              child: Row(
                children: [
                  SizedBox(
                    width: 132,
                    child: Text(
                      '${d.label} ${_signed(d.inputChange ?? 0, 1)}',
                      style: TokenText.bodyS,
                    ),
                  ),
                  Expanded(
                    child: _DriverBar(
                      share: biggest == 0
                          ? 0
                          : (d.contribution ?? 0).toDouble() / biggest,
                    ),
                  ),
                  SizedBox(
                    width: 56,
                    child: Text(
                      _signed(d.contribution ?? 0, 1),
                      textAlign: TextAlign.end,
                      style: TokenText.bodyS.copyWith(
                        fontWeight: FontWeight.w600,
                        fontFeatures: const [FontFeature.tabularFigures()],
                      ),
                    ),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}

/// A bar from the middle: left for a fall, right for a rise.
class _DriverBar extends StatelessWidget {
  const _DriverBar({required this.share});

  /// −1 to 1.
  final double share;

  @override
  Widget build(BuildContext context) => LayoutBuilder(
    builder: (context, constraints) {
      final half = constraints.maxWidth / 2;
      final width = half * share.abs().clamp(0, 1);
      return SizedBox(
        height: 12,
        child: Stack(
          children: [
            Positioned(
              left: half - 0.5,
              top: 0,
              bottom: 0,
              child: Container(width: 1, color: TokenColors.textMuted),
            ),
            Positioned(
              left: share < 0 ? half - width : half,
              top: 2,
              bottom: 2,
              child: Container(
                width: width,
                decoration: BoxDecoration(
                  color: TokenColors.accentLight,
                  borderRadius: BorderRadius.circular(4),
                ),
              ),
            ),
          ],
        ),
      );
    },
  );
}

/// The likely range on a line, with the reference lines and the estimate.
class _HowSure extends StatelessWidget {
  const _HowSure({
    required this.equation,
    required this.latest,
    required this.decimals,
  });

  final EstimateEquation equation;
  final EstimateResponseLatest latest;
  final int decimals;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final low = latest.low!.toDouble();
    final high = latest.high!.toDouble();
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.estimateHowSure),
          const SizedBox(height: TokenSpace.s10),
          Semantics(
            label: l10n.estimateLikely(
              _number(low, decimals),
              _number(high, decimals),
            ),
            child: SizedBox(
              height: 52,
              child: CustomPaint(
                size: Size.infinite,
                painter: _RangePainter(
                  low: low,
                  high: high,
                  value: (latest.value ?? 0).toDouble(),
                  lines: [
                    for (final l in equation.lines ?? const <EstimateLine>[])
                      (l.value ?? 0).toDouble(),
                  ],
                  decimals: decimals,
                ),
              ),
            ),
          ),
          if (equation.errorNote case final note?) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              note,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ],
      ),
    );
  }
}

class _RangePainter extends CustomPainter {
  _RangePainter({
    required this.low,
    required this.high,
    required this.value,
    required this.lines,
    required this.decimals,
  });

  final double low;
  final double high;
  final double value;
  final List<double> lines;
  final int decimals;

  @override
  void paint(Canvas canvas, Size size) {
    final lo = math.min(low, lines.fold(low, math.min)) * 0.9;
    final hi = math.max(high, lines.fold(high, math.max)) * 1.05;
    double x(double v) => (v - lo) / (hi - lo) * size.width;
    const y = 22.0;
    final track = Paint()..color = TokenColors.surfaceTrack;
    canvas.drawRRect(
      RRect.fromLTRBR(0, y - 6, size.width, y + 6, const Radius.circular(6)),
      track,
    );
    canvas.drawRRect(
      RRect.fromLTRBR(x(low), y - 6, x(high), y + 6, const Radius.circular(6)),
      Paint()..color = TokenColors.entryEstimated.withValues(alpha: 0.3),
    );
    final dash = Paint()
      ..color = TokenColors.chartReference
      ..strokeWidth = 1;
    for (final line in lines) {
      for (var d = y - 12; d < y + 12; d += 6) {
        canvas.drawLine(Offset(x(line), d), Offset(x(line), d + 3), dash);
      }
      _text(canvas, _number(line, 0), Offset(x(line), y + 16), center: true);
    }
    canvas
      ..drawCircle(Offset(x(value), y), 7, Paint()..color = TokenColors.bgBase)
      ..drawCircle(
        Offset(x(value), y),
        5.5,
        Paint()..color = TokenColors.accentLight,
      );
    _text(canvas, _number(low, decimals), Offset(x(low), 0), center: true);
    _text(canvas, _number(high, decimals), Offset(x(high), 0), center: true);
  }

  @override
  bool shouldRepaint(_RangePainter old) =>
      old.low != low || old.high != high || old.value != value;
}

/// The estimate over time: the likely range as a band, the estimates as a
/// line with a dot on each day measured, the reference lines, and any scan
/// readings as diamonds (FR-MEAS-07).
class EstimateChartPainter extends CustomPainter {
  EstimateChartPainter({
    required this.points,
    required this.scans,
    required this.lines,
    required this.decimals,
  });

  final List<EstimatePoint> points;
  final List<EstimateScan> scans;
  final List<EstimateLine> lines;
  final int decimals;

  static const _left = 36.0;
  static const _bottom = 20.0;

  @override
  void paint(Canvas canvas, Size size) {
    final dates = [
      for (final p in points) DateTime.parse(p.date!),
      for (final s in scans) DateTime.parse(s.date!),
    ]..sort();
    final scale = _scale(size, dates);
    _paintGrid(canvas, size, scale);
    _paintRange(canvas, scale);
    _paintReferences(canvas, size, scale);
    _paintEstimates(canvas, scale);
    _paintScans(canvas, scale);

    // First and last dates.
    final day = DateFormat('d MMM');
    _text(canvas, day.format(dates.first), Offset(_left, scale.h + 4));
    if (dates.length > 1) {
      _text(
        canvas,
        day.format(dates.last),
        Offset(size.width, scale.h + 4),
        alignRight: true,
      );
    }
  }

  _EstimateScale _scale(Size size, List<DateTime> dates) {
    final values = <double>[
      for (final p in points) ...[
        (p.value ?? 0).toDouble(),
        if (p.low != null) p.low!.toDouble(),
        if (p.high != null) p.high!.toDouble(),
      ],
      for (final s in scans) (s.value ?? 0).toDouble(),
      for (final l in lines) (l.value ?? 0).toDouble(),
    ];
    var lo = values.reduce(math.min);
    var hi = values.reduce(math.max);
    final pad = math.max((hi - lo) * 0.08, hi.abs() * 0.01 + 1e-6);
    lo -= pad;
    hi += pad;
    return _EstimateScale(
      first: dates.first,
      span: math.max(1, dates.last.difference(dates.first).inDays),
      lo: lo,
      hi: hi,
      w: size.width - _left - 8,
      h: size.height - _bottom,
      middle: points.length == 1 && scans.isEmpty,
    );
  }

  /// Grid and its labels.
  void _paintGrid(Canvas canvas, Size size, _EstimateScale s) {
    final grid = Paint()..color = TokenColors.chartGrid;
    for (var i = 0; i <= 4; i++) {
      final v = s.lo + (s.hi - s.lo) * i / 4;
      canvas.drawLine(Offset(_left, s.y(v)), Offset(size.width, s.y(v)), grid);
      _text(
        canvas,
        _number(v, decimals == 0 ? 0 : decimals),
        Offset(0, s.y(v) - 7),
      );
    }
  }

  /// The likely range: a band, or a pill on its one day.
  void _paintRange(Canvas canvas, _EstimateScale s) {
    double x(EstimatePoint p) => s.x(DateTime.parse(p.date!));
    final banded = points.where((p) => p.low != null && p.high != null);
    if (banded.length > 1) {
      final band = Path();
      final list = banded.toList();
      band.moveTo(x(list.first), s.y(list.first.high!.toDouble()));
      for (final p in list.skip(1)) {
        band.lineTo(x(p), s.y(p.high!.toDouble()));
      }
      for (final p in list.reversed) {
        band.lineTo(x(p), s.y(p.low!.toDouble()));
      }
      band.close();
      canvas.drawPath(
        band,
        Paint()..color = TokenColors.entryEstimated.withValues(alpha: 0.12),
      );
    } else if (banded.length == 1) {
      final p = banded.first;
      final cx = x(p);
      canvas.drawRRect(
        RRect.fromLTRBR(
          cx - 6,
          s.y(p.high!.toDouble()),
          cx + 6,
          s.y(p.low!.toDouble()),
          const Radius.circular(6),
        ),
        Paint()..color = TokenColors.entryEstimated.withValues(alpha: 0.18),
      );
    }
  }

  /// Reference lines, dashed and labelled.
  void _paintReferences(Canvas canvas, Size size, _EstimateScale s) {
    final reference = Paint()
      ..color = TokenColors.chartReference
      ..strokeWidth = 1;
    for (final line in lines) {
      final ly = s.y((line.value ?? 0).toDouble());
      for (var d = _left; d < size.width; d += 8) {
        canvas.drawLine(
          Offset(d, ly),
          Offset(math.min(d + 3, size.width), ly),
          reference,
        );
      }
      _text(
        canvas,
        '${_number(line.value ?? 0, decimals)} · ${line.label ?? ''}',
        Offset(_left + 4, ly - 15),
      );
    }
  }

  /// The estimates, as a line with a dot on each day.
  void _paintEstimates(Canvas canvas, _EstimateScale s) {
    Offset at(EstimatePoint p) =>
        Offset(s.x(DateTime.parse(p.date!)), s.y((p.value ?? 0).toDouble()));
    final stroke = Paint()
      ..color = TokenColors.accentLight
      ..strokeWidth = 2.5
      ..style = PaintingStyle.stroke;
    final path = Path();
    for (final (i, p) in points.indexed) {
      final o = at(p);
      i == 0 ? path.moveTo(o.dx, o.dy) : path.lineTo(o.dx, o.dy);
    }
    canvas.drawPath(path, stroke);
    for (final p in points) {
      final o = at(p);
      canvas
        ..drawCircle(o, 3.5, Paint()..color = TokenColors.bgBase)
        ..drawCircle(o, 3.5, stroke..strokeWidth = 2);
    }
  }

  /// Scans, as hollow diamonds.
  void _paintScans(Canvas canvas, _EstimateScale s) {
    final diamond = Paint()
      ..color = TokenColors.textPrimary
      ..strokeWidth = 1.8
      ..style = PaintingStyle.stroke;
    for (final scan in scans) {
      final o = Offset(
        s.x(DateTime.parse(scan.date!)),
        s.y((scan.value ?? 0).toDouble()),
      );
      canvas.drawPath(
        Path()
          ..moveTo(o.dx, o.dy - 6)
          ..lineTo(o.dx + 6, o.dy)
          ..lineTo(o.dx, o.dy + 6)
          ..lineTo(o.dx - 6, o.dy)
          ..close(),
        diamond,
      );
    }
  }

  @override
  bool shouldRepaint(EstimateChartPainter old) =>
      old.points != points || old.scans != scans || old.lines != lines;
}

/// Where an [EstimateChartPainter] puts a date and a value.
class _EstimateScale {
  const _EstimateScale({
    required this.first,
    required this.span,
    required this.lo,
    required this.hi,
    required this.w,
    required this.h,
    required this.middle,
  });

  final DateTime first;

  /// Days from the first date to the last, at least 1.
  final int span;
  final double lo;
  final double hi;

  /// The plot's width and height.
  final double w;
  final double h;

  /// Whether the only point sits in the middle.
  final bool middle;

  double x(DateTime d) =>
      EstimateChartPainter._left +
      4 +
      (middle ? w / 2 : d.difference(first).inDays / span * w);

  double y(double v) => h - (v - lo) / (hi - lo) * h;
}

/// What's missing for an estimate: the measurements and where to take them,
/// the profile facts, or taking them on the same day (FR-MEAS-07).
class _Needs extends StatelessWidget {
  const _Needs({required this.equation, required this.needs});

  final EstimateEquation equation;
  final EstimateNeeds? needs;

  /// The profile facts still to fill in, by name.
  List<String> _profile(AppLocalizations l10n) => [
    for (final field in needs?.profile ?? const <String>[])
      switch (field) {
        'sex' => l10n.estimateProfileSex,
        'dateOfBirth' => l10n.estimateProfileDob,
        'height' => l10n.estimateProfileHeight,
        _ => field,
      },
  ];

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final profile = _profile(l10n);
    final inputs = equation.inputs ?? const <EstimateInput>[];
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.estimateNeedsTitle),
          const SizedBox(height: TokenSpace.s8),
          Text(equation.about ?? '', style: TokenText.bodyS),
          if (needs?.underAge ?? false) ...[
            const SizedBox(height: TokenSpace.s10),
            Text(l10n.estimateNeedsUnderAge, style: TokenText.bodyS),
          ] else ...[
            if (inputs.isNotEmpty) ...[
              const SizedBox(height: TokenSpace.s12),
              Text(
                l10n.estimateNeedsMeasure,
                style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
              ),
              for (final input in inputs) _InputRow(input),
            ],
            if (needs?.noDayWithAll ?? false) ...[
              const SizedBox(height: TokenSpace.s10),
              Text(l10n.estimateNeedsSameDay, style: TokenText.bodyS),
            ],
            if (profile.isNotEmpty) ...[
              const SizedBox(height: TokenSpace.s10),
              Text(
                l10n.estimateNeedsProfile(profile.join(', ')),
                style: TokenText.bodyS,
              ),
            ],
            const SizedBox(height: TokenSpace.s12),
            OutlinedButton.icon(
              onPressed: () =>
                  context.go(AppRoutes.logStart(LogStart.measurement)),
              icon: const Icon(LucideIcons.ruler, size: 16),
              label: Text(l10n.estimateLogMeasurements),
            ),
          ],
        ],
      ),
    );
  }
}

/// A measurement to take: what it is, where on the body, and what for.
class _InputRow extends StatelessWidget {
  const _InputRow(this.input);

  final EstimateInput input;

  @override
  Widget build(BuildContext context) {
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return Padding(
      padding: const EdgeInsets.only(top: TokenSpace.s10),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Icon(
            LucideIcons.ruler,
            size: 20,
            color: TokenColors.accentLight,
          ),
          const SizedBox(width: TokenSpace.s10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  input.label ?? input.key ?? '',
                  style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
                ),
                if (input.site case final site?) Text(site, style: muted),
                if (input.purpose case final purpose?)
                  Text(purpose, style: muted),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

String _caution(AppLocalizations l10n, String caution) => switch (caution) {
  'OUTSIDE_AGES' => l10n.estimateCautionAges,
  'OUTSIDE_BMIS' => l10n.estimateCautionBmis,
  'BELOW_ZERO' => l10n.estimateCautionBelowZero,
  _ => caution,
};

/// The measurements behind an estimate, lower case and joined: "waist at
/// midpoint and upper thigh".
String _inputNames(List<EstimateTerm> terms) {
  final names = [
    for (final t in terms)
      if (t.measuredOn != null) (t.label ?? t.input ?? '').toLowerCase(),
  ];
  if (names.length < 2) return names.join();
  return '${names.sublist(0, names.length - 1).join(', ')} and ${names.last}';
}

String _date(String? iso) {
  final date = DateTime.tryParse(iso ?? '');
  return date == null ? '' : DateFormat('d MMM').format(date);
}

String _unit(String unit) => unit == 'ratio' ? '' : unit;

String _number(num value, int decimals) =>
    NumberFormat.decimalPatternDigits(decimalDigits: decimals)
        .format(value)
        .replaceAll('-', '−');

String _signed(num value, int decimals) {
  final text = _number(value.abs(), decimals);
  if (value > 0) return '+$text';
  if (value < 0) return '−$text';
  return text;
}

void _text(
  Canvas canvas,
  String text,
  Offset at, {
  bool center = false,
  bool alignRight = false,
}) {
  final painter = TextPainter(
    text: TextSpan(
      text: text,
      style: TokenText.caption.copyWith(color: TokenColors.textMuted),
    ),
    textDirection: TextDirection.ltr,
  )..layout();
  final dx = center
      ? at.dx - painter.width / 2
      : alignRight
      ? at.dx - painter.width
      : at.dx;
  painter.paint(canvas, Offset(dx, at.dy));
}
