part of 'bmr_working.dart';

// Resting burn's working: how far these days moved the figure, from the
// day before to now.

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

  _ScaleLine _line(AppLocalizations l10n, BmrScaleRow row) => _ScaleLine(
    label: row.label ?? '',
    text: _text(l10n, row),
    value: row.value!.toDouble(),
    give: row.plusMinus?.toDouble(),
    color: _color(row),
    strong: row.role == BmrScaleRowRole.figure,
  );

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
                  rows: [for (final row in rows) _line(l10n, row)],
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
          for (final note in [?b.movedNote, ?b.giveOrTakeNote]) ...[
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

  static const _x0 = 6.0;

  @override
  void paint(Canvas canvas, Size size) {
    if (rows.isEmpty) return;
    final (lo, hi, step) = _range();
    final x1 = size.width - 6;
    double x(double v) => _x0 + (v - lo) / (hi - lo) * (x1 - _x0);
    for (var i = 0; i < rows.length; i++) {
      _paintRow(canvas, rows[i], i * rowH, x1, x);
    }
    _paintAxis(canvas, size, lo, hi, step, x);
  }

  /// The scale's ends and the gap between its labels. It runs between round
  /// numbers, so there's a label at each end.
  (double, double, double) _range() {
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
    return ((lo / step).floor() * step, (hi / step).ceil() * step, step);
  }

  void _paintRow(
    Canvas canvas,
    _ScaleLine row,
    double y,
    double x1,
    double Function(double) x,
  ) {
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
      Offset(_x0, y),
      ink,
      bold: row.strong,
      width: math.max(0, x1 - _x0 - value.width - 8),
    );

    // Each row is a strip of the one scale: a hairline, the range expected
    // shaded on it where it's drawn, the give or take as a bar and the
    // number as a tick. No knob to drag.
    final mid = y + 32;
    final strip = Rect.fromLTRB(_x0, mid - 9, x1, mid + 9);
    if (rangeLow != null && rangeHigh != null) {
      canvas.drawRect(
        Rect.fromLTRB(x(rangeLow!), strip.top, x(rangeHigh!), strip.bottom),
        Paint()..color = TokenColors.accentLight.withValues(alpha: 0.08),
      );
    }
    canvas.drawLine(
      Offset(_x0, mid),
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

  /// The figures along the bottom. With many, every other one is labelled.
  void _paintAxis(
    Canvas canvas,
    Size size,
    double lo,
    double hi,
    double step,
    double Function(double) x,
  ) {
    final bottom = rows.length * rowH;
    final ticks = [for (var v = lo; v <= hi + step / 100; v += step) v];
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
