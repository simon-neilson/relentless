import 'dart:async';
import 'dart:ui' show Path, PathMetric;

import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';

/// Motion helpers (DESIGN.md §4). Every animated figure, card and chart goes
/// through these, so reduced motion, motion by mood and "only the first
/// time" work the same everywhere.

/// Whether the phone asks for reduced motion. Animations then become a
/// simple fade or nothing, and figures show their final value at once.
bool reduceMotion(BuildContext context) =>
    MediaQuery.maybeDisableAnimationsOf(context) ?? false;

/// The mood of a change (DESIGN.md §4, "Motion by mood"). A win is quick and
/// bright; something slipping or missed moves slowly and softly.
enum MotionMood {
  win,
  soft;

  Duration get duration => switch (this) {
    MotionMood.win => TokenMotion.base,
    MotionMood.soft => TokenMotion.soft,
  };

  Curve get curve => switch (this) {
    MotionMood.win => TokenMotion.emphasized,
    MotionMood.soft => TokenMotion.ease,
  };
}

/// Remembers which entrances have played in this run of the app, so cards
/// rise in on the first open of a day only, and a moment plays once.
abstract final class Entrances {
  static final _played = <String>{};

  /// True the first time it's asked about [key] in this run of the app.
  static bool firstTime(String key) => _played.add(key);

  @visibleForTesting
  static void reset() => _played.clear();
}

/// A number that moves from the value it showed last to its new one, so a
/// change reads as a change (DESIGN.md §4). The first time it shows, it
/// shows its value at once, unless [revealFrom] says where to count from as
/// a share of the value (0.9 counts the last tenth). Screen readers hear
/// only the final figure.
class AnimatedFigure extends StatelessWidget {
  const AnimatedFigure({
    super.key,
    required this.value,
    required this.format,
    this.style,
    this.revealFrom,
    this.duration = TokenMotion.reveal,
    this.curve = TokenMotion.emphasized,
  });

  final num value;
  final String Function(num value) format;
  final TextStyle? style;
  final double? revealFrom;
  final Duration duration;
  final Curve curve;

  @override
  Widget build(BuildContext context) {
    final end = value.toDouble();
    final start = revealFrom == null ? end : end * revealFrom!;
    final text = format(value);
    return Semantics(
      label: text,
      excludeSemantics: true,
      child: TweenAnimationBuilder<double>(
        tween: Tween(begin: start, end: end),
        duration: reduceMotion(context) ? Duration.zero : duration,
        curve: curve,
        builder: (context, shown, _) => Text(
          shown == end ? text : format(_like(value, shown)),
          style: style,
        ),
      ),
    );
  }

  // Keeps whole numbers whole while they count.
  static num _like(num target, double shown) =>
      target is int ? shown.round() : shown;
}

/// A card rising into place: a 14 px rise and a fade, [index] steps of
/// `motion.stagger` after the first. It plays only when [play] is true as it
/// first appears, which the caller decides with [Entrances.firstTime]. With
/// reduced motion it fades only.
class RiseIn extends StatefulWidget {
  const RiseIn({
    super.key,
    required this.child,
    this.index = 0,
    this.play = true,
    this.delay = Duration.zero,
  });

  final Widget child;
  final int index;
  final bool play;

  /// Waits this long before the first step, for words that follow a ring.
  final Duration delay;

  /// Cards after this many appear with the last one, so a long screen
  /// doesn't keep you waiting.
  static const maxStagger = 6;

  @override
  State<RiseIn> createState() => _RiseInState();
}

class _RiseInState extends State<RiseIn> with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: TokenMotion.base + TokenMotion.base ~/ 2,
  );
  Timer? _delay;

  @override
  void initState() {
    super.initState();
    if (!widget.play) {
      _controller.value = 1;
      return;
    }
    final steps = widget.index.clamp(0, RiseIn.maxStagger);
    _delay = Timer(widget.delay + TokenMotion.stagger * steps, () {
      if (mounted) _controller.forward();
    });
  }

  @override
  void dispose() {
    _delay?.cancel();
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final reduced = reduceMotion(context);
    final t = CurvedAnimation(
      parent: _controller,
      curve: TokenMotion.emphasized,
    );
    return AnimatedBuilder(
      animation: t,
      child: widget.child,
      builder: (context, child) => Opacity(
        opacity: t.value,
        child: reduced
            ? child
            : Transform.translate(
                offset: Offset(0, 14 * (1 - t.value)),
                child: child,
              ),
      ),
    );
  }
}

/// Runs 0 → 1 once over `motion.reveal`, for a chart drawing in or a ring
/// filling (DESIGN.md §4, "Charts"). With [play] false, or reduced motion,
/// it starts at 1. The axes and targets are drawn at 1 from the first frame;
/// only the data takes [builder]'s value.
class Reveal extends StatefulWidget {
  const Reveal({
    super.key,
    required this.builder,
    this.play = true,
    this.duration = TokenMotion.reveal,
    this.delay = Duration.zero,
  });

  final Widget Function(BuildContext context, double t) builder;
  final bool play;
  final Duration duration;
  final Duration delay;

  @override
  State<Reveal> createState() => _RevealState();
}

class _RevealState extends State<Reveal> with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: widget.duration,
  );
  Timer? _delay;
  bool _started = false;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;
    if (!widget.play || reduceMotion(context)) {
      _controller.value = 1;
    } else if (widget.delay == Duration.zero) {
      _controller.forward();
    } else {
      _delay = Timer(widget.delay, () {
        if (mounted) _controller.forward();
      });
    }
  }

  @override
  void dispose() {
    _delay?.cancel();
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final t = CurvedAnimation(
      parent: _controller,
      curve: TokenMotion.emphasized,
    );
    return AnimatedBuilder(
      animation: t,
      builder: (context, _) => widget.builder(context, t.value),
    );
  }
}

/// The first [fraction] of [path]'s length, for drawing a line in from its
/// start. A fraction of 1 or more gives the whole path back.
Path trimPath(Path path, double fraction) {
  if (fraction >= 1) return path;
  final out = Path();
  if (fraction <= 0) return out;
  final metrics = path.computeMetrics().toList();
  final total = metrics.fold<double>(0, (sum, m) => sum + m.length);
  var left = total * fraction;
  for (final PathMetric metric in metrics) {
    if (left <= 0) break;
    final take = left < metric.length ? left : metric.length;
    out.addPath(metric.extractPath(0, take), Offset.zero);
    left -= take;
  }
  return out;
}

/// The phone's feel for each kind of moment (DESIGN.md §4, "Haptics").
abstract final class Haptics {
  /// Something saved, undone, or a scrub reaching a day with data.
  static Future<void> tick() => HapticFeedback.selectionClick();

  /// A goal done for its period, or a ring closing.
  static Future<void> success() async {
    await HapticFeedback.mediumImpact();
    if (successGap > Duration.zero) await Future<void>.delayed(successGap);
    await HapticFeedback.lightImpact();
  }

  /// The pause between the success pattern's two taps. Tests set it to zero
  /// so no timer is left behind.
  @visibleForTesting
  static Duration successGap = const Duration(milliseconds: 90);
}
