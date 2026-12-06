part of 'goal_chart.dart';

// Goal chart: the layers the painter draws, one method each, and the helpers
// they share.

extension _Layers on GoalChartPainter {
  void _paintCorridor(Canvas canvas, _Scale s) {
    if (corridor.length < 2) return;
    final (plot, xDate, y) = (s.plot, s.xDate, s.y);
    final band = Path()
      ..moveTo(xDate(corridor.first.date), y(corridor.first.high));
    for (final c in corridor.skip(1)) {
      band.lineTo(xDate(c.date), y(c.high));
    }
    for (final c in corridor.reversed) {
      band.lineTo(xDate(c.date), y(c.low));
    }
    band.close();
    canvas
      ..save()
      ..clipRect(plot.inflate(1))
      ..drawPath(
        band,
        Paint()..color = TokenColors.accentLight.withValues(alpha: 0.16),
      )
      ..restore();
  }

  /// The comparison, faint and dashed, by position.
  void _paintComparison(Canvas canvas, _Scale s) {
    if (comparison.isEmpty) return;
    final n = points.length;
    final (xAt, y) = (s.xAt, s.y);
    final path = _line([
      for (var i = 0; i < comparison.length && i < n; i++)
        if (comparison[i].shown case final v?) Offset(xAt(i), y(v)),
    ]);
    for (final metric in path.computeMetrics()) {
      var d = 0.0;
      while (d < metric.length) {
        canvas.drawPath(
          metric.extractPath(d, math.min(d + 2, metric.length)),
          Paint()
            ..style = PaintingStyle.stroke
            ..strokeWidth = 1.4
            ..color = colour.withValues(alpha: 0.45),
        );
        d += 5;
      }
    }
  }

  /// The readings fade in behind the line.
  void _paintReadings(Canvas canvas, _Scale s) {
    final n = points.length;
    final (plot, xAt, y) = (s.plot, s.xAt, s.y);
    final readings = drawn.clamp(0.0, 1.0);
    final barWidth = math.max(1.5, plot.width / n * 0.6);
    for (var i = 0; i < n; i++) {
      final v = points[i].value;
      if (v == null) continue;
      if (bars) {
        final top = y(0) + (y(v) - y(0)) * readings;
        final bar = Paint()
          ..color = TokenColors.accentLight.withValues(alpha: 0.45);
        if (points[i].soFar) {
          bar
            ..style = PaintingStyle.stroke
            ..strokeWidth = 1.2;
        }
        canvas.drawRRect(
          RRect.fromRectAndRadius(
            Rect.fromPoints(
              Offset(xAt(i) - barWidth / 2, top),
              Offset(xAt(i) + barWidth / 2, y(0)),
            ),
            const Radius.circular(1),
          ),
          bar,
        );
      } else {
        _reading(canvas, Offset(xAt(i), y(v)), readings, dense: n > 120);
      }
    }
  }

  /// The trend, drawn in from its start, with a soft fill under it.
  void _paintTrend(Canvas canvas, _Scale s) {
    final n = points.length;
    final (plot, xAt, y) = (s.plot, s.xAt, s.y);
    final trend = [
      for (var i = 0; i < n; i++)
        if (points[i].trend case final t?) Offset(xAt(i), y(t)),
    ];
    if (trend.length > 1) {
      final line = trimPath(_line(trend), drawn);
      final reach = trend.first.dx + (trend.last.dx - trend.first.dx) * drawn;
      final area = Path.from(line)
        ..lineTo(math.min(reach, trend.last.dx), plot.bottom)
        ..lineTo(trend.first.dx, plot.bottom)
        ..close();
      canvas
        ..drawPath(
          area,
          Paint()
            ..shader = ui.Gradient.linear(
              Offset(0, plot.top),
              Offset(0, plot.bottom),
              [colour.withValues(alpha: 0.18), colour.withValues(alpha: 0)],
            ),
        )
        ..drawPath(
          line,
          Paint()
            ..style = PaintingStyle.stroke
            ..strokeWidth = 2.5
            ..strokeJoin = StrokeJoin.round
            ..strokeCap = StrokeCap.round
            ..color = colour,
        );
    }
  }

  /// The latest point, pulsing twice once the line is in.
  void _paintLatest(Canvas canvas, _Scale s) {
    final lastIndex = _lastWithData();
    if (lastIndex != null) {
      final at = Offset(s.xAt(lastIndex), s.y(points[lastIndex].shown!));
      if (pulse > 0) {
        canvas.drawCircle(
          at,
          4 + 10 * pulse,
          Paint()..color = colour.withValues(alpha: 0.35 * (1 - pulse)),
        );
      }
      canvas.drawCircle(at, 4, Paint()..color = colour);
    }
  }

  void _paintMarkers(Canvas canvas, _Scale s) {
    for (final m in markers) {
      final at = Offset(s.xDate(m.date), s.y(m.value));
      canvas
        ..drawCircle(at, 5, Paint()..color = TokenColors.bgBase)
        ..drawCircle(
          at,
          5,
          Paint()
            ..style = PaintingStyle.stroke
            ..strokeWidth = 2
            ..color = TokenColors.accentLight,
        );
      _text(
        canvas,
        m.label,
        at.translate(0, -14),
        centre: true,
        colour: TokenColors.accentLight,
      );
    }
  }

  /// The latest new low or high, called out once.
  void _paintNewLowOrHigh(Canvas canvas, _Scale s) {
    for (var i = points.length - 1; i >= 0; i--) {
      final p = points[i];
      final v = p.value ?? p.trend;
      if (v == null || !(p.newLow || p.newHigh)) continue;
      _pill(
        canvas,
        p.newLow ? labels.newLow : labels.newHigh,
        Offset(s.xAt(i), s.y(v)),
        s.plot,
        below: p.newLow,
      );
      break;
    }
  }

  int? _lastWithData() {
    for (var i = points.length - 1; i >= 0; i--) {
      if (points[i].shown != null) return i;
    }
    return null;
  }

  void _cursor(
    Canvas canvas,
    Rect plot,
    Offset at,
    ChartPoint p,
    double Function(double) y,
  ) {
    // A day with a reading and a trend shows both, joined.
    final reading = bars ? null : p.value;
    if (reading != null && p.trend != null) {
      final dot = Offset(at.dx, y(reading));
      canvas
        ..drawLine(
          dot,
          at,
          Paint()
            ..color = TokenColors.textPrimary.withValues(alpha: 0.5)
            ..strokeWidth = 1.5,
        )
        ..drawCircle(dot, 5.5, Paint()..color = TokenColors.bgBase)
        ..drawCircle(dot, 4, Paint()..color = TokenColors.textPrimary);
    }
    canvas
      ..drawLine(
        Offset(at.dx, plot.top),
        Offset(at.dx, plot.bottom),
        Paint()
          ..color = TokenColors.accentLight
          ..strokeWidth = 1,
      )
      ..drawCircle(at, 4.5, Paint()..color = TokenColors.bgBase)
      ..drawCircle(at, 2.5, Paint()..color = TokenColors.accentLight);
    final both = labels.readingAndTrend;
    final figure = reading != null && p.trend != null && both != null
        ? both(format(reading), format(p.trend!))
        : format(p.shown!);
    final text = _painter(
      '${formatDate(p.date)} · $figure',
      TokenText.caption.copyWith(
        color: TokenColors.textPrimary,
        fontWeight: FontWeight.w600,
      ),
    );
    final box = Size(text.width + 16, text.height + 8);
    final left = (at.dx - box.width / 2).clamp(
      plot.left,
      plot.right - box.width,
    );
    final rect = Rect.fromLTWH(left, plot.top - 6, box.width, box.height);
    canvas.drawRRect(
      RRect.fromRectAndRadius(rect, const Radius.circular(8)),
      Paint()..color = TokenColors.bgGlow,
    );
    text.paint(canvas, rect.topLeft.translate(8, 4));
  }

  void _pill(
    Canvas canvas,
    String label,
    Offset at,
    Rect plot, {
    required bool below,
  }) {
    final text = _painter(
      label,
      TokenText.caption.copyWith(
        color: TokenColors.textOnGradient,
        fontWeight: FontWeight.w700,
        fontSize: 11,
      ),
    );
    final box = Size(text.width + 14, text.height + 4);
    final left = (at.dx - box.width - 8).clamp(
      plot.left,
      plot.right - box.width,
    );
    final top = (below ? at.dy + 8 : at.dy - box.height - 8).clamp(
      plot.top,
      plot.bottom - box.height,
    );
    final rect = Rect.fromLTWH(left, top, box.width, box.height);
    canvas.drawRRect(
      RRect.fromRectAndRadius(rect, Radius.circular(box.height / 2)),
      Paint()
        ..shader = ui.Gradient.linear(
          rect.centerLeft,
          rect.centerRight,
          TokenGradients.brandColors,
          TokenGradients.brandStops,
        ),
    );
    text.paint(canvas, rect.topLeft.translate(7, 2));
  }

  /// The straight line at the rate shown: dashed, and where it runs on past
  /// today, a line at today and a ring with its label at the end.
  void _projection(
    Canvas canvas,
    Rect plot,
    double Function(DateTime) xDate,
    double Function(double) y,
  ) {
    final p = projection;
    if (p == null || drawn < 1) return;
    final from = Offset(xDate(p.from), y(p.fromValue));
    final to = Offset(xDate(p.to), y(p.toValue));
    final ink = TokenColors.textPrimary.withValues(alpha: 0.9);
    final label = p.label;
    if (label != null) _today(canvas, plot, from.dx);
    _dashed(
      canvas,
      from,
      to,
      Paint()
        ..color = ink
        ..strokeWidth = 2
        ..strokeCap = StrokeCap.round,
      on: 6,
      off: 5,
    );
    if (label == null) return;
    canvas
      ..drawCircle(to, 4.5, Paint()..color = TokenColors.bgBase)
      ..drawCircle(
        to,
        4.5,
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = 2
          ..color = ink,
      );
    final text = _painter(
      label,
      TokenText.caption.copyWith(
        color: TokenColors.textPrimary,
        fontWeight: FontWeight.w600,
      ),
    );
    final below = to.dy + 10 + text.height < plot.bottom;
    text.paint(
      canvas,
      Offset(
        (to.dx - text.width).clamp(plot.left, plot.right - text.width),
        below ? to.dy + 8 : to.dy - 8 - text.height,
      ),
    );
  }

  /// A faint line at today, named, where the chart runs on past it.
  void _today(Canvas canvas, Rect plot, double x) {
    canvas.drawLine(
      Offset(x, plot.top),
      Offset(x, plot.bottom),
      Paint()
        ..color = TokenColors.textPrimary.withValues(alpha: 0.25)
        ..strokeWidth = 1,
    );
    if (labels.today case final today?) {
      _text(canvas, today, Offset(x, plot.top + 4), centre: true);
    }
  }
}

/// A reading: a ring, so it reads apart from the trend line; a small dot
/// where there are too many for rings.
void _reading(Canvas canvas, Offset at, double shown, {required bool dense}) {
  final ink = TokenColors.textPrimary.withValues(alpha: 0.85 * shown);
  if (dense) {
    canvas.drawCircle(at, 1.8, Paint()..color = ink);
    return;
  }
  canvas
    ..drawCircle(
      at,
      2.8,
      Paint()..color = TokenColors.bgBase.withValues(alpha: shown),
    )
    ..drawCircle(
      at,
      2.8,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.3
        ..color = ink,
    );
}

Path _line(List<Offset> points) {
  final path = Path();
  for (final (i, p) in points.indexed) {
    i == 0 ? path.moveTo(p.dx, p.dy) : path.lineTo(p.dx, p.dy);
  }
  return path;
}

void _dashed(
  Canvas canvas,
  Offset from,
  Offset to,
  Paint paint, {
  required double on,
  required double off,
}) {
  final length = (to - from).distance;
  final step = (to - from) / length;
  for (var d = 0.0; d < length; d += on + off) {
    canvas.drawLine(
      from + step * d,
      from + step * math.min(d + on, length),
      paint,
    );
  }
}

TextPainter _painter(String text, TextStyle style) => TextPainter(
  text: TextSpan(text: text, style: style),
  textDirection: TextDirection.ltr,
)..layout();

void _text(
  Canvas canvas,
  String text,
  Offset at, {
  bool right = false,
  bool centre = false,
  Color colour = TokenColors.textMuted,
}) {
  final painter = _painter(
    text,
    TokenText.caption.copyWith(fontSize: 10, color: colour),
  );
  final dx = right
      ? at.dx - painter.width
      : centre
      ? at.dx - painter.width / 2
      : at.dx;
  painter.paint(canvas, Offset(dx, at.dy - painter.height / 2));
}

class _Scale {
  const _Scale({
    required this.plot,
    required this.count,
    required this.first,
    required this.days,
    required this.low,
    required this.high,
    required this.pad,
  });

  final Rect plot;

  /// How many days the chart has.
  final int count;
  final DateTime first;
  final int days;
  final double low;
  final double high;
  final double pad;

  double xAt(int i) =>
      count == 1 ? plot.center.dx : plot.left + plot.width * i / (count - 1);

  double xDate(DateTime d) =>
      plot.left + plot.width * d.difference(first).inDays / days;

  double y(double v) => plot.bottom - (v - low) / (high - low) * plot.height;
}
