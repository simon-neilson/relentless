part of 'estimate_screen.dart';

// Estimate screen: the chart, the range bar and the dashed pill, drawn by hand.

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
