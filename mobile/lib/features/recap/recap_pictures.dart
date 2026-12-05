import 'dart:math' as math;

import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../theme/tokens.g.dart';
import '../../ui/motion.dart';
import 'recap_data.dart';

/// The pictures on Your week's cards (DESIGN.md §8, "Your week"). Each draws
/// in once with [Reveal] unless [play] is false or motion is reduced, and
/// none uses the error colour.

final _weekday = DateFormat('EEEEE');

/// The week's goal ring: a segment per goal judged, in its status colour,
/// and a muted segment for one that couldn't be judged.
class RecapRing extends StatelessWidget {
  const RecapRing({
    super.key,
    required this.statuses,
    this.size = 168,
    this.stroke = 14,
    this.play = true,
    this.child,
  });

  final List<RecapGoalStatus?> statuses;
  final double size;
  final double stroke;
  final bool play;
  final Widget? child;

  @override
  Widget build(BuildContext context) {
    return SizedBox.square(
      dimension: size,
      child: Reveal(
        play: play,
        builder: (context, t) => CustomPaint(
          painter: _RingPainter(statuses, stroke, t),
          child: Center(child: child),
        ),
      ),
    );
  }
}

class _RingPainter extends CustomPainter {
  _RingPainter(this.statuses, this.stroke, this.t);

  final List<RecapGoalStatus?> statuses;
  final double stroke;
  final double t;

  @override
  void paint(Canvas canvas, Size size) {
    final rect = Rect.fromLTWH(
      stroke / 2,
      stroke / 2,
      size.width - stroke,
      size.height - stroke,
    );
    final track = Paint()
      ..color = TokenColors.surfaceTrack
      ..style = PaintingStyle.stroke
      ..strokeWidth = stroke;
    canvas.drawArc(rect, 0, math.pi * 2, false, track);
    final n = statuses.length;
    if (n == 0) return;
    final gap = n == 1 ? 0.0 : 0.08;
    final each = (math.pi * 2) / n;
    for (var i = 0; i < n; i++) {
      final paint = Paint()
        ..color = recapStatusColour(statuses[i])
        ..style = PaintingStyle.stroke
        ..strokeCap = n == 1 ? StrokeCap.round : StrokeCap.butt
        ..strokeWidth = stroke;
      final sweep = (each - gap) * t;
      if (sweep <= 0) continue;
      canvas.drawArc(
        rect,
        -math.pi / 2 + i * each + gap / 2,
        sweep,
        false,
        paint,
      );
    }
  }

  @override
  bool shouldRepaint(_RingPainter old) =>
      old.t != t || old.statuses != statuses || old.stroke != stroke;
}

/// The week's 7 days as bars, with the target dashed across them. A day met
/// is in the good colour, any other day muted, and a day with no data has
/// no bar at all: no data is never zero.
class RecapDayBars extends StatelessWidget {
  const RecapDayBars({
    super.key,
    required this.days,
    this.target,
    this.play = true,
    this.height = 120,
  });

  final List<RecapDay> days;
  final num? target;
  final bool play;
  final double height;

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        SizedBox(
          height: height,
          child: Reveal(
            play: play,
            builder: (context, t) => CustomPaint(
              size: Size.infinite,
              painter: _BarsPainter(days, target, t),
            ),
          ),
        ),
        const SizedBox(height: TokenSpace.s8),
        _WeekdayRow(days: days),
      ],
    );
  }
}

class _BarsPainter extends CustomPainter {
  _BarsPainter(this.days, this.target, this.t);

  final List<RecapDay> days;
  final num? target;
  final double t;

  @override
  void paint(Canvas canvas, Size size) {
    final values = [for (final d in days) d.value?.toDouble()];
    final top = [
      ...values.whereType<double>(),
      if (target != null) target!.toDouble(),
    ].fold<double>(0, math.max);
    if (top <= 0) return;
    final slot = size.width / math.max(days.length, 1);
    final width = slot * 0.56;
    for (var i = 0; i < days.length; i++) {
      final v = values[i];
      final x = slot * i + (slot - width) / 2;
      if (v == null) {
        final dot = Paint()..color = TokenColors.surfaceTrack;
        canvas.drawCircle(Offset(x + width / 2, size.height - 3), 3, dot);
        continue;
      }
      final h = math.max(size.height * (v / top) * t, v > 0 ? 4.0 : 0.0);
      final colour = days[i].met == true
          ? TokenColors.statusGood
          : TokenColors.textMuted.withValues(alpha: 0.5);
      canvas.drawRRect(
        RRect.fromRectAndRadius(
          Rect.fromLTWH(x, size.height - h, width, h),
          const Radius.circular(TokenRadius.chip / 2),
        ),
        Paint()..color = colour,
      );
    }
    if (target != null) {
      final y = size.height - size.height * (target!.toDouble() / top);
      final dash = Paint()
        ..color = TokenColors.textTarget
        ..strokeWidth = 1.5;
      for (var x = 0.0; x < size.width; x += 10) {
        canvas.drawLine(
          Offset(x, y),
          Offset(math.min(x + 5, size.width), y),
          dash,
        );
      }
    }
  }

  @override
  bool shouldRepaint(_BarsPainter old) =>
      old.t != t || old.days != days || old.target != target;
}

/// A habit's week: a dot a day, filled where it was ticked.
class RecapDayDots extends StatelessWidget {
  const RecapDayDots({super.key, required this.days});

  final List<RecapDay> days;

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        Row(
          children: [
            for (final d in days)
              Expanded(
                child: Center(
                  child: Container(
                    width: 28,
                    height: 28,
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      color: d.value == 1
                          ? TokenColors.statusGood
                          : TokenColors.surfacePill,
                      border: Border.all(
                        color: d.value == null
                            ? TokenColors.surfaceTrack
                            : TokenColors.borderGlass,
                      ),
                    ),
                  ),
                ),
              ),
          ],
        ),
        const SizedBox(height: TokenSpace.s8),
        _WeekdayRow(days: days),
      ],
    );
  }
}

/// A level's week, such as weight: its readings as a line. Days without a
/// reading are skipped, not drawn as zero.
class RecapLevelLine extends StatelessWidget {
  const RecapLevelLine({
    super.key,
    required this.days,
    this.play = true,
    this.height = 110,
  });

  final List<RecapDay> days;
  final bool play;
  final double height;

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        SizedBox(
          height: height,
          child: Reveal(
            play: play,
            builder: (context, t) => CustomPaint(
              size: Size.infinite,
              painter: _LinePainter(days, t),
            ),
          ),
        ),
        const SizedBox(height: TokenSpace.s8),
        _WeekdayRow(days: days),
      ],
    );
  }
}

class _LinePainter extends CustomPainter {
  _LinePainter(this.days, this.t);

  final List<RecapDay> days;
  final double t;

  @override
  void paint(Canvas canvas, Size size) {
    final points = <(int, double)>[
      for (var i = 0; i < days.length; i++)
        if (days[i].value case final v?) (i, v.toDouble()),
    ];
    if (points.isEmpty) return;
    final lo = points.map((p) => p.$2).reduce(math.min);
    final hi = points.map((p) => p.$2).reduce(math.max);
    final span = hi - lo == 0 ? 1.0 : hi - lo;
    final slot = size.width / math.max(days.length, 1);
    Offset at((int, double) p) => Offset(
      slot * p.$1 + slot / 2,
      size.height * 0.1 + size.height * 0.8 * (1 - (p.$2 - lo) / span),
    );
    final path = Path()..moveTo(at(points.first).dx, at(points.first).dy);
    for (final p in points.skip(1)) {
      path.lineTo(at(p).dx, at(p).dy);
    }
    canvas.drawPath(
      trimPath(path, t),
      Paint()
        ..color = TokenColors.accentLight
        ..style = PaintingStyle.stroke
        ..strokeWidth = 3
        ..strokeCap = StrokeCap.round
        ..strokeJoin = StrokeJoin.round,
    );
    if (t >= 1) {
      for (final p in points) {
        canvas.drawCircle(at(p), 3.5, Paint()..color = TokenColors.textPrimary);
      }
    }
  }

  @override
  bool shouldRepaint(_LinePainter old) => old.t != t || old.days != days;
}

/// The week's days with a mark on each day that had a session. Days
/// without one are left plain (FR-COACH-11).
class RecapSessionDays extends StatelessWidget {
  const RecapSessionDays({
    super.key,
    required this.weekStart,
    required this.days,
  });

  final DateTime weekStart;
  final Set<String> days;

  @override
  Widget build(BuildContext context) {
    final week = [for (var i = 0; i < 7; i++) weekStart.add(Duration(days: i))];
    return Row(
      children: [
        for (final day in week)
          Expanded(
            child: Column(
              children: [
                Container(
                  width: 30,
                  height: 30,
                  decoration: BoxDecoration(
                    shape: BoxShape.circle,
                    color: days.contains(_iso(day))
                        ? TokenColors.entryOut
                        : TokenColors.surfacePill,
                  ),
                ),
                const SizedBox(height: TokenSpace.s8),
                Text(
                  _weekday.format(day),
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
              ],
            ),
          ),
      ],
    );
  }
}

String _iso(DateTime d) => DateFormat('yyyy-MM-dd').format(d);

class _WeekdayRow extends StatelessWidget {
  const _WeekdayRow({required this.days});

  final List<RecapDay> days;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        for (final d in days)
          Expanded(
            child: Text(
              switch (DateTime.tryParse(d.date ?? '')) {
                final day? => _weekday.format(day),
                null => '',
              },
              textAlign: TextAlign.center,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ),
      ],
    );
  }
}
