part of 'bmr_working.dart';

// Resting burn's working: the charts' keys.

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
