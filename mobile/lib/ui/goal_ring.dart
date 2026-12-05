import 'dart:math' as math;

import 'package:flutter/foundation.dart' show listEquals;
import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';
import 'motion.dart';

/// One goal's share of a [GoalRing]: how far along it is (past 1 when it's
/// beyond its target) and its status colour.
@immutable
class GoalRingSegment {
  const GoalRingSegment({required this.progress, required this.colour});

  final double progress;
  final Color colour;

  @override
  bool operator ==(Object other) =>
      other is GoalRingSegment &&
      other.progress == progress &&
      other.colour == colour;

  @override
  int get hashCode => Object.hash(progress, colour);
}

/// The goal ring (DESIGN.md §6 `GoalRing`): one segment per goal, 6° apart,
/// each filled by how far along its goal is in its status colour over
/// `surface.track`. A goal past its target laps its segment with a darker
/// end. Segments fill from their last value; on [reveal] they fill from
/// empty one after another. [onClosed] runs when a segment reaches full
/// while showing, for the light tick (§4 Moments).
class GoalRing extends StatefulWidget {
  const GoalRing({
    super.key,
    required this.segments,
    this.size = 116,
    this.stroke = 11,
    this.center,
    this.reveal = false,
    this.semanticsLabel,
    this.onClosed,
  });

  final List<GoalRingSegment> segments;
  final double size;
  final double stroke;
  final Widget? center;
  final bool reveal;
  final String? semanticsLabel;
  final VoidCallback? onClosed;

  /// How far past full a lap can go, so a goal far beyond its target still
  /// reads as one segment.
  static const maxLap = 0.5;

  @override
  State<GoalRing> createState() => _GoalRingState();
}

class _GoalRingState extends State<GoalRing>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(vsync: this);
  late List<double> _from;
  late List<double> _to;

  List<double> get _targets => [
    for (final s in widget.segments)
      s.progress.clamp(0.0, 1.0 + GoalRing.maxLap),
  ];

  @override
  void initState() {
    super.initState();
    _to = _targets;
    _from = widget.reveal ? List.filled(_to.length, 0) : List.of(_to);
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_controller.value == 0 && !_controller.isAnimating) _run(first: true);
  }

  @override
  void didUpdateWidget(GoalRing old) {
    super.didUpdateWidget(old);
    final next = _targets;
    if (!_same(next, _to)) {
      final shown = _shown(_controller.value);
      final closing = [
        for (var i = 0; i < next.length; i++)
          next[i] >= 1 && (i >= shown.length || shown[i] < 1),
      ].any((c) => c);
      _from = [
        for (var i = 0; i < next.length; i++) i < shown.length ? shown[i] : 0,
      ];
      _to = next;
      _run();
      if (closing) widget.onClosed?.call();
    }
  }

  void _run({bool first = false}) {
    final reduced = reduceMotion(context);
    if (reduced || _same(_from, _to)) {
      _controller.value = 1;
      return;
    }
    final stagger = first && widget.reveal
        ? const Duration(milliseconds: 80) * (_to.length - 1)
        : Duration.zero;
    _controller
      ..duration = TokenMotion.reveal + stagger
      ..forward(from: 0);
  }

  static bool _same(List<double> a, List<double> b) {
    if (a.length != b.length) return false;
    for (var i = 0; i < a.length; i++) {
      if ((a[i] - b[i]).abs() > 1e-6) return false;
    }
    return true;
  }

  // Each segment's value at overall time t; on a reveal each starts 80 ms
  // after the one before.
  List<double> _shown(double t) {
    final n = _to.length;
    final total = _controller.duration?.inMilliseconds ?? 1;
    final step = n > 1 && total > TokenMotion.reveal.inMilliseconds
        ? (total - TokenMotion.reveal.inMilliseconds) / (n - 1) / total
        : 0.0;
    final span = 1 - step * (n - 1);
    return [
      for (var i = 0; i < n; i++)
        () {
          final local = ((t - step * i) / span).clamp(0.0, 1.0);
          final eased = TokenMotion.emphasized.transform(local);
          final from = i < _from.length ? _from[i] : 0.0;
          return from + (_to[i] - from) * eased;
        }(),
    ];
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: widget.semanticsLabel,
      container: true,
      excludeSemantics: widget.semanticsLabel != null,
      child: SizedBox.square(
        dimension: widget.size,
        child: AnimatedBuilder(
          animation: _controller,
          builder: (context, child) => CustomPaint(
            painter: GoalRingPainter(
              values: _shown(_controller.value),
              colours: [for (final s in widget.segments) s.colour],
              stroke: widget.stroke,
            ),
            child: child,
          ),
          child: widget.center == null ? null : Center(child: widget.center),
        ),
      ),
    );
  }
}

/// Paints a [GoalRing] at the given segment values.
class GoalRingPainter extends CustomPainter {
  GoalRingPainter({
    required this.values,
    required this.colours,
    required this.stroke,
  });

  final List<double> values;
  final List<Color> colours;
  final double stroke;

  static const _gapDegrees = 6.0;

  @override
  void paint(Canvas canvas, Size size) {
    final n = values.length;
    final rect = Rect.fromCircle(
      center: size.center(Offset.zero),
      radius: (size.shortestSide - stroke) / 2,
    );
    Paint paint(Color c) => Paint()
      ..color = c
      ..style = PaintingStyle.stroke
      ..strokeWidth = stroke
      ..strokeCap = StrokeCap.round;

    if (n == 0) {
      canvas.drawArc(
        rect,
        0,
        math.pi * 2,
        false,
        paint(TokenColors.surfaceTrack),
      );
      return;
    }
    final seg = math.pi * 2 / n;
    // With one goal there's no gap; round caps need room on either side.
    final gap = n == 1 ? 0.0 : _gapDegrees * math.pi / 180;
    final capAngle = n == 1 ? 0.0 : stroke / 2 / rect.width * 2;
    final sweepMax = seg - gap - capAngle * 2;
    for (var i = 0; i < n; i++) {
      final start = -math.pi / 2 + seg * i + gap / 2 + capAngle;
      canvas.drawArc(
        rect,
        start,
        n == 1 ? math.pi * 2 : sweepMax,
        false,
        paint(TokenColors.surfaceTrack),
      );
      final v = values[i];
      if (v <= 0) continue;
      final full = n == 1 ? math.pi * 2 : sweepMax;
      canvas.drawArc(
        rect,
        start,
        full * v.clamp(0.0, 1.0),
        false,
        paint(colours[i]),
      );
      if (v > 1) {
        // The lap: a thinner arc just inside the ring, from the start, so
        // going past the target reads as extra rather than a different fill.
        final lap = full * (v - 1).clamp(0.0, GoalRing.maxLap);
        final inner = rect.deflate(stroke * 0.95);
        canvas.drawArc(
          inner,
          start,
          lap,
          false,
          paint(
            Color.alphaBlend(Colors.black.withValues(alpha: 0.35), colours[i]),
          )..strokeWidth = stroke * 0.45,
        );
      }
    }
  }

  @override
  bool shouldRepaint(GoalRingPainter old) =>
      old.stroke != stroke ||
      !listEquals(old.values, values) ||
      !listEquals(old.colours, colours);
}
