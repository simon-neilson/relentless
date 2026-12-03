import 'dart:async';

import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';
import 'goal_ring.dart';
import 'motion.dart';

/// Moments (DESIGN.md §4 "Moments"): the two ways a win lands. Both play
/// once, which the caller decides with [Entrances.firstTime], and both show
/// their end state at once with reduced motion.

/// How big a reached moment is.
enum MomentSize {
  /// A goal reached for good: the splash's bloom and sweep, the ring drawing
  /// round a trophy, the figure in Display Hero.
  goal,

  /// A milestone on the way to a goal: the same card without the bloom, a
  /// smaller ring and the figure in Display XL.
  milestone,
}

/// A light sweep crossing [child] once, white at 16% on a 105° band, for a
/// goal done in its row and the reached card (DESIGN.md §4).
class LightSweep extends StatefulWidget {
  const LightSweep({
    super.key,
    required this.child,
    this.play = true,
    this.delay = Duration.zero,
    this.strength = 0.16,
    this.borderRadius = BorderRadius.zero,
  });

  final Widget child;
  final bool play;
  final Duration delay;
  final double strength;
  final BorderRadius borderRadius;

  @override
  State<LightSweep> createState() => _LightSweepState();
}

class _LightSweepState extends State<LightSweep>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 1200),
  );
  Timer? _timer;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _maybePlay(widget.play && _controller.status == AnimationStatus.dismissed);
  }

  @override
  void didUpdateWidget(LightSweep old) {
    super.didUpdateWidget(old);
    _maybePlay(widget.play && !old.play);
  }

  void _maybePlay(bool go) {
    if (!go || reduceMotion(context)) return;
    _timer?.cancel();
    _timer = Timer(widget.delay, () {
      if (mounted) _controller.forward(from: 0);
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Stack(
      children: [
        widget.child,
        Positioned.fill(
          child: IgnorePointer(
            child: ClipRRect(
              borderRadius: widget.borderRadius,
              child: AnimatedBuilder(
                animation: _controller,
                builder: (context, _) {
                  final t = TokenMotion.ease.transform(_controller.value);
                  if (_controller.value == 0 || _controller.value == 1) {
                    return const SizedBox.shrink();
                  }
                  return DecoratedBox(
                    decoration: BoxDecoration(
                      gradient: LinearGradient(
                        begin: Alignment(-1 + 4 * t - 1.6, -0.3),
                        end: Alignment(-1 + 4 * t - 0.4, 0.3),
                        colors: [
                          Colors.white.withValues(alpha: 0),
                          Colors.white.withValues(alpha: widget.strength),
                          Colors.white.withValues(alpha: 0),
                        ],
                      ),
                    ),
                  );
                },
              ),
            ),
          ),
        ),
      ],
    );
  }
}

/// The moment for a goal done for its day or week, round its row: a light
/// sweep, a 1.1 s `status.good` glow and the success haptic, when [play]
/// turns true (DESIGN.md §4 "Done in the row"). The row itself fills its
/// bar, swaps its chip and adds to its streak.
class DoneSweep extends StatefulWidget {
  const DoneSweep({
    super.key,
    required this.child,
    required this.play,
    this.borderRadius = const BorderRadius.all(
      Radius.circular(TokenRadius.tile),
    ),
  });

  final Widget child;
  final bool play;
  final BorderRadius borderRadius;

  @override
  State<DoneSweep> createState() => _DoneSweepState();
}

class _DoneSweepState extends State<DoneSweep>
    with SingleTickerProviderStateMixin {
  late final AnimationController _glow = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 1100),
  );
  bool _played = false;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _maybePlay();
  }

  @override
  void didUpdateWidget(DoneSweep old) {
    super.didUpdateWidget(old);
    _maybePlay();
  }

  void _maybePlay() {
    if (!widget.play || _played) return;
    _played = true;
    unawaited(Haptics.success());
    if (!reduceMotion(context)) _glow.forward(from: 0);
  }

  @override
  void dispose() {
    _glow.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _glow,
      child: LightSweep(
        play: widget.play,
        borderRadius: widget.borderRadius,
        child: widget.child,
      ),
      builder: (context, child) {
        // Up to 35% at 30% of the way, then back to nothing.
        final v = _glow.value;
        final a = v == 0 ? 0.0 : (v < 0.3 ? v / 0.3 : (1 - v) / 0.7) * 0.35;
        return DecoratedBox(
          decoration: BoxDecoration(
            borderRadius: widget.borderRadius,
            boxShadow: a <= 0
                ? const []
                : [
                    BoxShadow(
                      color: TokenColors.statusGood.withValues(alpha: a),
                      blurRadius: 34,
                    ),
                  ],
          ),
          child: child,
        );
      },
    );
  }
}

/// A figure and what it is, under a reached moment ("6.4 kg" / "down since
/// 1 Oct").
typedef MomentFact = ({String value, String label});

/// The card for a goal reached, or a milestone on the way (DESIGN.md §4
/// "Reached"). It plays when it first shows with [play]: the bloom (goal
/// size only), the ring drawing round a trophy, the words rising in, and the
/// success haptic. With reduced motion, or [play] false, it shows its end
/// state.
class ReachedMoment extends StatefulWidget {
  const ReachedMoment({
    super.key,
    required this.label,
    required this.figure,
    this.unit,
    this.subtitle,
    this.facts = const [],
    this.actions = const [],
    this.size = MomentSize.goal,
    this.play = true,
  });

  /// "Goal reached", or "Milestone 2 of 6".
  final String label;

  /// The figure, already formatted ("82.0").
  final String figure;
  final String? unit;

  /// One line on how ("Weight 82 kg by 1 March, 6 weeks early").
  final InlineSpan? subtitle;

  /// Up to three facts under it.
  final List<MomentFact> facts;

  /// Its answers, such as Raise it, Keep and Retire.
  final List<Widget> actions;
  final MomentSize size;
  final bool play;

  @override
  State<ReachedMoment> createState() => _ReachedMomentState();
}

class _ReachedMomentState extends State<ReachedMoment>
    with SingleTickerProviderStateMixin {
  late final AnimationController _bloom = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 1600),
  );
  bool _started = false;
  Timer? _haptic;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;
    if (!widget.play || reduceMotion(context)) {
      _bloom.value = 1;
    } else {
      _bloom.forward();
      _haptic = Timer(TokenMotion.reveal, () => unawaited(Haptics.success()));
    }
  }

  @override
  void dispose() {
    _haptic?.cancel();
    _bloom.dispose();
    super.dispose();
  }

  bool get _goal => widget.size == MomentSize.goal;

  @override
  Widget build(BuildContext context) {
    final play = widget.play && !reduceMotion(context);
    final ringSize = _goal ? 132.0 : 84.0;
    const radius = BorderRadius.all(Radius.circular(26));
    var rise = 0;
    Widget riseIn(Widget child) => RiseIn(
      index: rise++,
      delay: Duration(milliseconds: _goal ? 550 : 250),
      play: play,
      child: child,
    );

    final card = Container(
      width: double.infinity,
      padding: EdgeInsets.fromLTRB(
        TokenSpace.s20,
        _goal ? 26 : TokenSpace.s18,
        TokenSpace.s20,
        TokenSpace.s20,
      ),
      decoration: BoxDecoration(
        borderRadius: radius,
        gradient: RadialGradient(
          center: const Alignment(0, -1),
          radius: 1.2,
          colors: [
            TokenColors.accentBlue.withValues(alpha: _goal ? 0.55 : 0.35),
            TokenColors.bgGlow.withValues(alpha: 0.6),
            TokenColors.bgBase.withValues(alpha: 0.9),
          ],
          stops: const [0, 0.45, 1],
        ),
        border: Border.all(
          color: TokenColors.accentLight.withValues(alpha: 0.4),
        ),
        boxShadow: [
          BoxShadow(
            color: const Color(0xFF4078FF)
                .withValues(alpha: _goal ? 0.35 : 0.2),
            blurRadius: 60,
          ),
        ],
      ),
      child: Stack(
        clipBehavior: Clip.none,
        alignment: Alignment.topCenter,
        children: [
          if (_goal)
            Positioned(
              top: ringSize / 2 - 150,
              child: IgnorePointer(child: _Bloom(animation: _bloom)),
            ),
          Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              GoalRing(
                size: ringSize,
                stroke: _goal ? 10 : 8,
                reveal: play,
                segments: const [
                  GoalRingSegment(progress: 1, colour: TokenColors.accentLight),
                ],
                center: Icon(
                  LucideIcons.trophy,
                  size: _goal ? 44 : 30,
                  color: TokenColors.textPrimary,
                ),
              ),
              SizedBox(height: _goal ? TokenSpace.s18 : TokenSpace.s12),
              riseIn(
                Text(
                  widget.label.toUpperCase(),
                  textAlign: TextAlign.center,
                  style: TokenText.label.copyWith(
                    color: TokenColors.accentLight,
                    fontWeight: FontWeight.w700,
                    fontFamily: TokenFonts.display,
                    fontSize: _goal ? 15 : 13,
                    letterSpacing: _goal ? 2.4 : 1.6,
                  ),
                ),
              ),
              const SizedBox(height: TokenSpace.s4),
              riseIn(
                _Figure(figure: widget.figure, unit: widget.unit, hero: _goal),
              ),
              if (widget.subtitle case final subtitle?) ...[
                const SizedBox(height: TokenSpace.s8),
                riseIn(
                  Text.rich(
                    subtitle,
                    textAlign: TextAlign.center,
                    style: TokenText.body.copyWith(
                      color: TokenColors.textPrimary,
                    ),
                  ),
                ),
              ],
              if (widget.facts.isNotEmpty) ...[
                const SizedBox(height: TokenSpace.s14),
                riseIn(
                  Wrap(
                    alignment: WrapAlignment.center,
                    spacing: TokenSpace.s18,
                    runSpacing: TokenSpace.s8,
                    children: [
                      for (final fact in widget.facts.take(3))
                        Column(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            Text(
                              fact.value,
                              style: TokenText.displayM.copyWith(
                                color: TokenColors.textPrimary,
                              ),
                            ),
                            Text(
                              fact.label,
                              style: TokenText.caption.copyWith(
                                color: TokenColors.textMuted,
                                fontSize: 12,
                              ),
                            ),
                          ],
                        ),
                    ],
                  ),
                ),
              ],
              if (widget.actions.isNotEmpty) ...[
                const SizedBox(height: TokenSpace.s18),
                riseIn(
                  Wrap(
                    alignment: WrapAlignment.center,
                    spacing: TokenSpace.s10,
                    runSpacing: TokenSpace.s8,
                    children: widget.actions,
                  ),
                ),
              ],
            ],
          ),
        ],
      ),
    );

    return Semantics(
      container: true,
      liveRegion: widget.play,
      child: LightSweep(
        play: play,
        delay: const Duration(milliseconds: 350),
        strength: 0.22,
        borderRadius: radius,
        child: ClipRRect(borderRadius: radius, child: card),
      ),
    );
  }
}

class _Figure extends StatelessWidget {
  const _Figure({required this.figure, required this.unit, required this.hero});

  final String figure;
  final String? unit;
  final bool hero;

  @override
  Widget build(BuildContext context) {
    final style = (hero ? TokenText.displayHero : TokenText.displayXL).copyWith(
      fontSize: hero ? 60 : null,
      color: TokenColors.textPrimary,
      height: 1,
    );
    final text = Text.rich(
      TextSpan(
        text: figure,
        children: [
          if (unit != null)
            TextSpan(
              text: ' $unit',
              style: style.copyWith(fontSize: (style.fontSize ?? 34) * 0.4),
            ),
        ],
      ),
      style: style,
    );
    // Gradient text: white into accent.light, top to bottom (DESIGN.md §1).
    return ShaderMask(
      blendMode: BlendMode.srcIn,
      shaderCallback: (bounds) => const LinearGradient(
        begin: Alignment.topCenter,
        end: Alignment.bottomCenter,
        colors: [TokenColors.textPrimary, TokenColors.accentLight],
        stops: [0.3, 1],
      ).createShader(bounds),
      child: text,
    );
  }
}

/// The splash's bloom (DESIGN.md §5): light swelling behind the ring, then
/// settling at about half.
class _Bloom extends StatelessWidget {
  const _Bloom({required this.animation});

  final Animation<double> animation;

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: animation,
      builder: (context, _) {
        final t = TokenMotion.emphasized.transform(animation.value);
        final opacity = animation.value < 0.45
            ? animation.value / 0.45
            : 1 - (animation.value - 0.45) / 0.55 * 0.45;
        return Opacity(
          opacity: opacity.clamp(0.0, 1.0),
          child: Transform.scale(
            scale: 0.4 + 0.75 * t,
            child: Container(
              width: 300,
              height: 300,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                gradient: RadialGradient(
                  colors: [
                    TokenColors.accentLight.withValues(alpha: 0.55),
                    TokenColors.accentBlue.withValues(alpha: 0),
                  ],
                  stops: const [0, 0.65],
                ),
              ),
            ),
          ),
        );
      },
    );
  }
}
