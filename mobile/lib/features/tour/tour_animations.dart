import 'dart:math' as math;

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../theme/tokens.g.dart';
import '../../ui/brand_mark.dart';
import '../startup/splash_handover.dart';

/// Step 1: the splash's ring and mark settle into place, then glow softly.
///
/// On the very first launch the ring starts exactly where the splash left it,
/// so the splash carries straight on into the tour without a cut (NFR-UX-07).
class WelcomeAnimation extends ConsumerStatefulWidget {
  const WelcomeAnimation({super.key});

  @override
  ConsumerState<WelcomeAnimation> createState() => _WelcomeAnimationState();
}

class _WelcomeAnimationState extends ConsumerState<WelcomeAnimation>
    with TickerProviderStateMixin {
  final _ringKey = GlobalKey();
  late final _settle = AnimationController(
    vsync: this,
    duration: TokenMotion.slow,
  );
  late final _glow = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 2400),
  );

  /// How far the ring starts from its place, when it comes from the splash.
  Offset _from = Offset.zero;

  @override
  void initState() {
    super.initState();
    _settle.value = 1;
    WidgetsBinding.instance.addPostFrameCallback((_) => _takeOverFromSplash());
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (MediaQuery.disableAnimationsOf(context)) {
      _glow.stop();
    } else if (!_glow.isAnimating) {
      _glow.repeat(reverse: true);
    }
  }

  void _takeOverFromSplash() {
    final splashRing = ref.read(splashHandoverProvider.notifier).takeRing();
    final box = _ringKey.currentContext?.findRenderObject() as RenderBox?;
    if (splashRing == null || box == null || !mounted) return;
    if (MediaQuery.disableAnimationsOf(context)) return;
    final here = box.localToGlobal(Offset.zero) & box.size;
    setState(() => _from = splashRing.center - here.center);
    // Hold still while the splash fades away, then settle.
    _settle.value = 0;
    Future<void>.delayed(TokenMotion.slow, () {
      if (mounted) _settle.forward();
    });
  }

  @override
  void dispose() {
    _settle.dispose();
    _glow.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: Listenable.merge([_settle, _glow]),
      builder: (context, child) {
        final settled = TokenMotion.ease.transform(_settle.value);
        return Transform.translate(
          offset: _from * (1 - settled),
          child: CustomPaint(
            painter: _GlowPainter(0.35 + 0.25 * _glow.value),
            child: child,
          ),
        );
      },
      child: SizedBox.square(
        key: _ringKey,
        dimension: 132,
        child: const Stack(
          alignment: Alignment.center,
          children: [BrandRing(), BrandMark()],
        ),
      ),
    );
  }
}

class _GlowPainter extends CustomPainter {
  _GlowPainter(this.intensity);

  final double intensity;

  @override
  void paint(Canvas canvas, Size size) {
    final center = size.center(Offset.zero);
    final radius = size.width * 1.1;
    final glow = TokenGlow.action.color;
    canvas.drawCircle(
      center,
      radius,
      Paint()
        ..shader = RadialGradient(
          colors: [
            glow.withValues(alpha: glow.a * intensity),
            glow.withValues(alpha: 0),
          ],
        ).createShader(Rect.fromCircle(center: center, radius: radius)),
    );
  }

  @override
  bool shouldRepaint(_GlowPainter oldDelegate) =>
      oldDelegate.intensity != intensity;
}

/// The last step: a padlock drawn with the brand gradient, its shackle closing, over
/// and over. Still and closed when reduced motion is on.
class LockAnimation extends StatefulWidget {
  const LockAnimation({super.key});

  @override
  State<LockAnimation> createState() => _LockAnimationState();
}

class _LockAnimationState extends State<LockAnimation>
    with SingleTickerProviderStateMixin {
  late final _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 2600),
  );

  /// Open, close, hold closed, then open again for the next loop.
  static final _openness = TweenSequence<double>([
    TweenSequenceItem(tween: ConstantTween(1), weight: 15),
    TweenSequenceItem(
      tween: Tween(
        begin: 1.0,
        end: 0.0,
      ).chain(CurveTween(curve: Curves.easeInCubic)),
      weight: 20,
    ),
    TweenSequenceItem(tween: ConstantTween(0), weight: 50),
    TweenSequenceItem(
      tween: Tween(
        begin: 0.0,
        end: 1.0,
      ).chain(CurveTween(curve: TokenMotion.ease)),
      weight: 15,
    ),
  ]);

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (MediaQuery.disableAnimationsOf(context)) {
      _controller.stop();
      _controller.value = 0.5; // closed
    } else if (!_controller.isAnimating) {
      _controller.repeat();
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _controller,
      builder: (context, _) => CustomPaint(
        size: const Size(120, 140),
        painter: _LockPainter(openness: _openness.transform(_controller.value)),
      ),
    );
  }
}

class _LockPainter extends CustomPainter {
  _LockPainter({required this.openness});

  /// 0 is closed; 1 is the shackle fully raised.
  final double openness;

  @override
  void paint(Canvas canvas, Size size) {
    const stroke = 8.0;
    final bodyTop = size.height * 0.48;
    final body = RRect.fromRectAndRadius(
      Rect.fromLTRB(
        stroke / 2,
        bodyTop,
        size.width - stroke / 2,
        size.height - stroke / 2,
      ),
      const Radius.circular(TokenRadius.tile),
    );
    final gradient = const LinearGradient(
      begin: Alignment.bottomLeft,
      end: Alignment.topRight,
      colors: TokenGradients.brandColors,
      stops: TokenGradients.brandStops,
    ).createShader(Offset.zero & size);

    // The shackle: a U whose legs drop into the body as it closes.
    final shackleWidth = size.width * 0.56;
    final left = (size.width - shackleWidth) / 2;
    final lift = openness * size.height * 0.14;
    final archTop = stroke / 2 + size.height * 0.14 - lift;
    final legBottom = bodyTop + stroke - lift;
    final shackle = Path()
      ..moveTo(left, legBottom)
      ..lineTo(left, archTop + shackleWidth / 2)
      ..arcTo(
        Rect.fromLTWH(left, archTop, shackleWidth, shackleWidth),
        math.pi,
        math.pi,
        false,
      )
      ..lineTo(left + shackleWidth, legBottom);

    final line = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = stroke
      ..strokeCap = StrokeCap.round
      ..shader = gradient;

    canvas
      ..drawPath(shackle, line)
      ..drawRRect(body, Paint()..color = TokenColors.surfaceGlass)
      ..drawRRect(body, line);

    // The keyhole.
    final keyhole = Offset(
      size.width / 2,
      bodyTop + (size.height - bodyTop) * 0.45,
    );
    canvas
      ..drawCircle(keyhole, 7, Paint()..shader = gradient)
      ..drawLine(
        keyhole,
        keyhole.translate(0, 16),
        Paint()
          ..shader = gradient
          ..strokeWidth = 6
          ..strokeCap = StrokeCap.round,
      );
  }

  @override
  bool shouldRepaint(_LockPainter oldDelegate) =>
      oldDelegate.openness != openness;
}
