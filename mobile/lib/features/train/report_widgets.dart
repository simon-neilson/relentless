import 'package:material_ui/material_ui.dart';

import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import 'train_format.dart';

/// A report's card: a `GlassCard` with a `SectionLabel`, an optional muted
/// note on the right (often a unit) and a muted line under the heading.
class ReportCard extends StatelessWidget {
  const ReportCard({
    super.key,
    required this.label,
    required this.children,
    this.trailing,
    this.note,
    this.hero = false,
  });

  final String label;
  final String? trailing;
  final String? note;
  final bool hero;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) => GlassCard(
    hero: hero,
    padding: const EdgeInsets.fromLTRB(
      TokenSpace.s16,
      TokenSpace.s14,
      TokenSpace.s16,
      TokenSpace.s16,
    ),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            Expanded(child: SectionLabel(label)),
            if (trailing != null) Text(trailing!, style: reportMuted),
          ],
        ),
        if (note != null) ...[
          const SizedBox(height: TokenSpace.s4),
          Text(note!, style: reportMuted),
        ],
        const SizedBox(height: TokenSpace.s10),
        ...children,
      ],
    ),
  );
}

/// Secondary details: Caption in `text.muted`, tabular figures.
final reportMuted = TokenText.caption.copyWith(
  fontSize: 12,
  color: TokenColors.textMuted,
  fontFeatures: const [FontFeature.tabularFigures()],
);

/// Figures in a report row: Body S 600, tabular.
final reportFigure = TokenText.bodyS.copyWith(
  fontSize: 13,
  fontWeight: FontWeight.w600,
  fontFeatures: const [FontFeature.tabularFigures()],
);

/// The colour of a change: `accent.light` up, `status.warning` down, muted
/// flat, as on the block grid and the Sessions list.
Color changeColour(num? percent) => percent == null || percent == 0
    ? TokenColors.textMuted
    : percent > 0
    ? TokenColors.accentLight
    : TokenColors.statusWarning;

/// "▲ 11.8%", "▼ 0.6%" or "0.0%": the arrow says which way, so colour is never
/// the only signal.
String changeText(num percent) {
  final arrow = percent > 0
      ? '▲ '
      : percent < 0
      ? '▼ '
      : '';
  return '$arrow${TrainFormat.percent(percent.abs()).replaceFirst('+', '')}';
}

/// A change as a small pill: the arrow and percentage over a 14% tint of its
/// colour with a 50% edge (DESIGN.md §6, the status pill).
class DeltaChip extends StatelessWidget {
  const DeltaChip(this.percent, {super.key, this.suffix});

  final num percent;

  /// Muted words after the pill, such as "against Block 3".
  final String? suffix;

  @override
  Widget build(BuildContext context) {
    final colour = changeColour(percent);
    final pill = Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
      decoration: BoxDecoration(
        color: colour.withValues(alpha: 0.14),
        borderRadius: BorderRadius.circular(TokenRadius.pill),
        border: Border.all(color: colour.withValues(alpha: 0.5)),
      ),
      child: Text(
        changeText(percent),
        style: TokenText.caption.copyWith(
          fontSize: 11,
          fontWeight: FontWeight.w600,
          color: colour,
          fontFeatures: const [FontFeature.tabularFigures()],
        ),
      ),
    );
    if (suffix == null) return pill;
    return Wrap(
      crossAxisAlignment: WrapCrossAlignment.center,
      spacing: 6,
      runSpacing: 4,
      children: [
        pill,
        Text(suffix!, style: reportMuted),
      ],
    );
  }
}

/// A status pill with an icon and words in [colour] over a 14% tint with a
/// 50% edge, so colour is never the only signal.
class StatusPill extends StatelessWidget {
  const StatusPill({
    super.key,
    required this.icon,
    required this.text,
    required this.colour,
  });

  final IconData icon;
  final String text;
  final Color colour;

  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
    decoration: BoxDecoration(
      color: colour.withValues(alpha: 0.14),
      borderRadius: BorderRadius.circular(TokenRadius.pill),
      border: Border.all(color: colour.withValues(alpha: 0.5)),
    ),
    child: Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Icon(icon, size: 12, color: colour),
        const SizedBox(width: TokenSpace.s4),
        Flexible(
          child: Text(
            text,
            style: TokenText.caption.copyWith(
              fontSize: 11,
              fontWeight: FontWeight.w600,
              color: colour,
            ),
          ),
        ),
      ],
    ),
  );
}

/// A share of something as a bar: an `accent.light` fill over an outlined
/// `surface.track`, like `MacroBar` without a target.
class ShareBar extends StatelessWidget {
  const ShareBar(this.share, {super.key, this.height = 8, this.colour});

  /// 0 to 1.
  final double share;
  final double height;
  final Color? colour;

  @override
  Widget build(BuildContext context) => Container(
    height: height,
    decoration: BoxDecoration(
      color: TokenColors.surfaceTrack,
      borderRadius: BorderRadius.circular(TokenRadius.pill),
      border: Border.all(color: TokenColors.borderGlass),
    ),
    child: FractionallySizedBox(
      alignment: Alignment.centerLeft,
      widthFactor: share.clamp(0, 1).toDouble(),
      child: DecoratedBox(
        decoration: BoxDecoration(
          color: colour ?? TokenColors.accentLight,
          borderRadius: BorderRadius.circular(TokenRadius.pill),
        ),
      ),
    ),
  );
}

/// A hairline between rows of a card.
class ReportDivider extends StatelessWidget {
  const ReportDivider({super.key});

  @override
  Widget build(BuildContext context) =>
      const Divider(height: 1, thickness: 1, color: TokenColors.borderGlass);
}

/// A legend key: a short solid or dashed line.
class ChartKey extends StatelessWidget {
  const ChartKey({super.key, required this.color, this.dashed = false});

  final Color color;
  final bool dashed;

  @override
  Widget build(BuildContext context) => SizedBox(
    width: 18,
    height: 3,
    child: dashed
        ? Row(
            children: [
              for (var i = 0; i < 3; i++)
                Expanded(
                  child: Container(
                    margin: const EdgeInsets.only(right: 2),
                    color: color,
                  ),
                ),
            ],
          )
        : ColoredBox(color: color),
  );
}

/// Two series over the sessions, each scaled to its own range: e1RM solid,
/// volume dashed (DESIGN.md §1: lines differ by dash, not just colour).
class LinesPainter extends CustomPainter {
  LinesPainter(this.series);

  final List<List<double?>> series;

  @override
  void paint(Canvas canvas, Size size) {
    final grid = Paint()..color = TokenColors.chartGrid;
    for (var i = 0; i <= 3; i++) {
      canvas.drawLine(
        Offset(0, size.height * i / 3),
        Offset(size.width, size.height * i / 3),
        grid,
      );
    }
    for (final (index, values) in series.indexed) {
      final known = values.whereType<double>();
      if (known.isEmpty) continue;
      final lo = known.reduce((a, b) => a < b ? a : b);
      final hi = known.reduce((a, b) => a > b ? a : b);
      final span = hi - lo == 0 ? 1 : hi - lo;
      final points = <Offset>[
        for (final (i, v) in values.indexed)
          if (v != null)
            Offset(
              values.length == 1
                  ? size.width / 2
                  : size.width * i / (values.length - 1),
              size.height - 6 - (size.height - 12) * (v - lo) / span,
            ),
      ];
      final paint = Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = index == 0 ? 2.5 : 2
        ..color = index == 0
            ? TokenColors.textPrimary
            : TokenColors.accentLight;
      for (var i = 1; i < points.length; i++) {
        if (index == 1) {
          _dashed(canvas, points[i - 1], points[i], paint);
        } else {
          canvas.drawLine(points[i - 1], points[i], paint);
        }
      }
      for (final p in points) {
        canvas.drawCircle(p, 2.5, paint..style = PaintingStyle.fill);
        paint.style = PaintingStyle.stroke;
      }
    }
  }

  static void _dashed(Canvas canvas, Offset a, Offset b, Paint paint) {
    final length = (b - a).distance;
    final direction = (b - a) / length;
    for (var d = 0.0; d < length; d += 10) {
      canvas.drawLine(
        a + direction * d,
        a + direction * (d + 6 > length ? length : d + 6),
        paint,
      );
    }
  }

  @override
  bool shouldRepaint(LinesPainter old) => old.series != series;
}
