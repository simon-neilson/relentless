import 'dart:math' as math;

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/brand_mark.dart';
import '../auth/account_scope.dart';
import 'app_startup.dart';
import 'splash_handover.dart';

/// The animated splash on a cold start (NFR-UX-07, DESIGN.md §5).
///
/// It picks up from Android's system splash, which shows the mark inside the
/// ring's track at the centre of the same `bg.base` background
/// (`res/drawable/ic_splash.xml`). The first frame here draws exactly that, so
/// there's no cut. Then a blue bloom swells behind the mark, the ring draws
/// itself round it with the brand gradient, and the wordmark rises into place.
/// After [TokenSplash.total] it hands over to [appStartupProvider]'s
/// destination, or as soon as that's ready if it takes longer. A tap skips the
/// animation. With reduced motion on, it's a simple fade.
class SplashScreen extends ConsumerStatefulWidget {
  const SplashScreen({super.key});

  @override
  ConsumerState<SplashScreen> createState() => _SplashScreenState();
}

class _SplashScreenState extends ConsumerState<SplashScreen>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller;
  _SplashTimeline? _timeline;
  bool _handoverDue = false;
  bool _hapticDone = false;
  bool _left = false;
  final _ringKey = GlobalKey();

  @override
  void initState() {
    super.initState();
    _controller =
        AnimationController(vsync: this, duration: _SplashTimeline.length)
          ..addListener(_onTick)
          ..forward();
    // Starting afresh after a session ended: the splash has played already.
    if (ref.read(accountRestartedProvider)) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) _skip();
      });
    }
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    // Reduced motion is read once: the splash is over before it could change.
    _timeline ??= _SplashTimeline(
      _controller,
      reduceMotion: MediaQuery.disableAnimationsOf(context),
    );
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _onTick() {
    final elapsed = _SplashTimeline.length * _controller.value;
    if (!_hapticDone && elapsed >= _SplashTimeline.bloomPeak) {
      _hapticDone = true;
      HapticFeedback.lightImpact();
    }
    if (!_handoverDue && elapsed >= TokenSplash.total) {
      _handoverDue = true;
      _leaveWhenReady();
    }
  }

  void _skip() {
    _hapticDone = true;
    _controller.value = 1;
  }

  void _leaveWhenReady() {
    if (_left || !_handoverDue || !mounted) return;
    if (ref.read(appStartupProvider) case AsyncData(:final value)) {
      _left = true;
      // The welcome tour picks the ring up from here.
      final ring = _ringKey.currentContext?.findRenderObject() as RenderBox?;
      ref
          .read(splashHandoverProvider.notifier)
          .leave(
            ring: ring == null
                ? null
                : ring.localToGlobal(Offset.zero) & ring.size,
          );
      context.go(value);
    }
  }

  @override
  Widget build(BuildContext context) {
    ref.listen(appStartupProvider, (_, _) => _leaveWhenReady());
    final timeline = _timeline!;

    return Semantics(
      label: AppLocalizations.of(context).appTitle,
      onTap: _skip,
      onTapHint: AppLocalizations.of(context).splashSkipHint,
      // The label already says what the wordmark says.
      excludeSemantics: true,
      child: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: _skip,
        child: Material(
          color: TokenColors.bgBase,
          child: AnimatedBuilder(
            animation: _controller,
            builder: (context, _) => Stack(
              fit: StackFit.expand,
              children: [
                CustomPaint(painter: _BloomPainter(timeline.bloom.value)),
                // The ring sits at the centre of the screen, where the system
                // splash drew it, with equal space above and below. The
                // wordmark hangs under it.
                Column(
                  children: [
                    const Spacer(),
                    SizedBox.square(
                      key: _ringKey,
                      dimension: 132,
                      child: Stack(
                        alignment: Alignment.center,
                        children: [
                          BrandRing(progress: timeline.ring.value),
                          const BrandMark(),
                        ],
                      ),
                    ),
                    Expanded(
                      child: Align(
                        alignment: Alignment.topCenter,
                        child: Padding(
                          padding: const EdgeInsets.only(top: TokenSpace.s28),
                          child: _Rise(
                            timeline.wordmark,
                            child: const Wordmark(),
                          ),
                        ),
                      ),
                    ),
                  ],
                ),
                if (timeline.sweep case final sweep?)
                  CustomPaint(painter: _SweepPainter(sweep.value)),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// The splash's animation tracks, all driven by one controller.
///
/// The times come from the design tokens (`splash` in tokens.json).
class _SplashTimeline {
  _SplashTimeline(
    AnimationController controller, {
    required bool reduceMotion,
  }) {
    if (reduceMotion) {
      final fade = CurvedAnimation(
        parent: controller,
        curve: _interval(Duration.zero, TokenMotion.slow),
      );
      bloom = fade.drive(Tween(begin: 0, end: _bloomRest));
      ring = kAlwaysCompleteAnimation;
      wordmark = _RiseAnimation(fade, offset: 0);
      sweep = null;
      return;
    }

    bloom = controller.drive(
      TweenSequence([
        TweenSequenceItem(
          tween: Tween(
            begin: 0.0,
            end: 1.0,
          ).chain(CurveTween(curve: Curves.easeOut)),
          weight: _bloomPeakFraction,
        ),
        TweenSequenceItem(
          tween: Tween(
            begin: 1.0,
            end: _bloomRest,
          ).chain(CurveTween(curve: Curves.easeInOut)),
          weight: 1 - _bloomPeakFraction,
        ),
      ]).chain(
        CurveTween(
          curve: _interval(TokenSplash.bloomStart, TokenSplash.bloomDuration),
        ),
      ),
    );
    ring = CurvedAnimation(
      parent: controller,
      curve: _interval(
        TokenSplash.ringDrawStart,
        TokenSplash.ringDrawDuration,
        TokenMotion.ease,
      ),
    );
    wordmark = _RiseAnimation(
      CurvedAnimation(
        parent: controller,
        curve: _interval(
          TokenSplash.wordmarkRiseStart,
          TokenSplash.wordmarkRiseDuration,
          TokenMotion.ease,
        ),
      ),
      offset: TokenSplash.wordmarkRiseOffsetPx,
    );
    sweep = CurvedAnimation(
      parent: controller,
      curve: _interval(TokenSplash.sweepStart, TokenSplash.sweepDuration),
    );
  }

  /// The whole animation, to the end of its last track. The handover starts at
  /// [TokenSplash.total], and the last tracks finish under the fade into the app.
  static final Duration length = [
    TokenSplash.bloomStart + TokenSplash.bloomDuration,
    TokenSplash.ringDrawStart + TokenSplash.ringDrawDuration,
    TokenSplash.wordmarkRiseStart + TokenSplash.wordmarkRiseDuration,
    TokenSplash.sweepStart + TokenSplash.sweepDuration,
  ].reduce((a, b) => a > b ? a : b);

  /// The bloom peaks at about 770 ms of 1,400 (DESIGN.md §5), then settles.
  static const _bloomPeakFraction = 0.55;
  static const _bloomRest = 0.6;
  static final Duration bloomPeak =
      TokenSplash.bloomStart + TokenSplash.bloomDuration * _bloomPeakFraction;

  late final Animation<double> bloom;
  late final Animation<double> ring;
  late final _RiseAnimation wordmark;

  /// Null with reduced motion on.
  late final Animation<double>? sweep;

  static Interval _interval(
    Duration start,
    Duration duration, [
    Curve curve = Curves.linear,
  ]) {
    double fraction(Duration time) =>
        time.inMicroseconds / length.inMicroseconds;
    return Interval(fraction(start), fraction(start + duration), curve: curve);
  }
}

/// Fades a child in while it rises [offset] pixels into place.
class _RiseAnimation {
  _RiseAnimation(this.progress, {required this.offset});

  final Animation<double> progress;
  final double offset;
}

class _Rise extends StatelessWidget {
  const _Rise(this.animation, {required this.child});

  final _RiseAnimation animation;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final t = animation.progress.value;
    return Opacity(
      opacity: t,
      child: Transform.translate(
        offset: Offset(0, animation.offset * (1 - t)),
        child: child,
      ),
    );
  }
}

/// The blue glow behind the mark. [intensity] runs from 0 to 1.
class _BloomPainter extends CustomPainter {
  _BloomPainter(this.intensity);

  final double intensity;

  @override
  void paint(Canvas canvas, Size size) {
    if (intensity <= 0) return;
    final center = size.center(Offset.zero);
    final radius = size.shortestSide * (0.35 + 0.4 * intensity);
    final glow = TokenGlow.action.color;
    final paint = Paint()
      ..shader = RadialGradient(
        colors: [
          glow.withValues(alpha: glow.a * intensity),
          TokenColors.bgGlow.withValues(alpha: 0.5 * intensity),
          TokenColors.bgBase.withValues(alpha: 0),
        ],
        stops: const [0, 0.45, 1],
      ).createShader(Rect.fromCircle(center: center, radius: radius));
    canvas.drawCircle(center, radius, paint);
  }

  @override
  bool shouldRepaint(_BloomPainter oldDelegate) =>
      oldDelegate.intensity != intensity;
}

/// A faint band of light passing diagonally from the top left to the bottom
/// right. [position] runs from 0 (off screen, top left) to 1 (off screen,
/// bottom right).
class _SweepPainter extends CustomPainter {
  _SweepPainter(this.position);

  final double position;

  @override
  void paint(Canvas canvas, Size size) {
    if (position <= 0 || position >= 1) return;
    final diagonal = math.sqrt(
      size.width * size.width + size.height * size.height,
    );
    final bandWidth = diagonal * 0.3;
    final light = Colors.white.withValues(alpha: TokenSplash.sweepOpacity);

    canvas
      ..save()
      ..translate(size.width / 2, size.height / 2)
      ..rotate(math.pi / 4)
      ..translate((position * 2 - 1) * (diagonal + bandWidth) / 2, 0);
    final band = Rect.fromCenter(
      center: Offset.zero,
      width: bandWidth,
      height: diagonal,
    );
    canvas
      ..drawRect(
        band,
        Paint()
          ..shader = LinearGradient(
            colors: [
              light.withValues(alpha: 0),
              light,
              light.withValues(alpha: 0),
            ],
          ).createShader(band),
      )
      ..restore();
  }

  @override
  bool shouldRepaint(_SweepPainter oldDelegate) =>
      oldDelegate.position != position;
}
