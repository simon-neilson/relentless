import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';
import 'motion.dart';

/// A goal's bar (DESIGN.md §6 `GoalBar`): how far along it is, in its status
/// colour, with a charged leading edge, and the pace line's tick for a
/// by-date goal. It fills from the value it showed last, never from zero
/// after the first time; a win settles quickly and a slip softly (§4).
class GoalBar extends StatelessWidget {
  const GoalBar({
    super.key,
    required this.progress,
    required this.colour,
    this.pace,
    this.mood = MotionMood.win,
    this.reveal = false,
  });

  /// How far along, 0 to 1. More than 1 shows full.
  final double progress;
  final Color colour;

  /// Where the pace line is today, 0 to 1; null for none.
  final double? pace;

  /// How a change moves: quick for a win, soft for a slip.
  final MotionMood mood;

  /// Fills from empty the first time it shows, for the first open of the day.
  final bool reveal;

  static const double height = 10;
  static const double _tickHeight = 18;
  static const double _edge = 22;

  @override
  Widget build(BuildContext context) {
    final fill = progress.clamp(0.0, 1.0);
    return Semantics(
      container: true,
      excludeSemantics: true,
      child: SizedBox(
        height: _tickHeight,
        child: LayoutBuilder(
          builder: (context, constraints) {
            final width = constraints.maxWidth;
            return TweenAnimationBuilder<double>(
              tween: Tween(begin: reveal ? 0 : fill, end: fill),
              duration: reduceMotion(context)
                  ? Duration.zero
                  : (reveal ? TokenMotion.reveal : mood.duration),
              curve: reveal ? TokenMotion.emphasized : mood.curve,
              builder: (context, shown, _) => Stack(
                clipBehavior: Clip.none,
                alignment: Alignment.centerLeft,
                children: [
                  Container(
                    height: height,
                    decoration: BoxDecoration(
                      color: TokenColors.surfaceTrack,
                      borderRadius: BorderRadius.circular(height / 2),
                      border: Border.all(
                        color: TokenColors.borderGlass.withValues(alpha: 0.10),
                      ),
                    ),
                  ),
                  if (shown > 0)
                    _Fill(
                      width: (width * shown).clamp(height, width),
                      colour: colour,
                    ),
                  if (pace case final at?)
                    Positioned(
                      key: const ValueKey('goalPaceTick'),
                      left: (width * at - 1).clamp(0, width - 2),
                      child: Container(
                        width: 2,
                        height: _tickHeight,
                        decoration: BoxDecoration(
                          color: TokenColors.textPrimary,
                          borderRadius: BorderRadius.circular(1),
                          boxShadow: const [
                            BoxShadow(
                              color: TokenColors.bgDeep,
                              spreadRadius: 2,
                            ),
                          ],
                        ),
                      ),
                    ),
                ],
              ),
            );
          },
        ),
      ),
    );
  }
}

/// The filled part: the status colour, its last 22 px fading to white at
/// 75% so the end reads as charged (DESIGN.md §6).
class _Fill extends StatelessWidget {
  const _Fill({required this.width, required this.colour});

  final double width;
  final Color colour;

  @override
  Widget build(BuildContext context) {
    final edge = (GoalBar._edge / width).clamp(0.0, 1.0);
    return Container(
      key: const ValueKey('goalBarFill'),
      width: width,
      height: GoalBar.height,
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(GoalBar.height / 2),
        gradient: LinearGradient(
          colors: [
            colour,
            colour,
            Color.alphaBlend(
              TokenColors.textPrimary.withValues(alpha: 0.75),
              colour,
            ),
          ],
          stops: [0, 1 - edge, 1],
        ),
      ),
    );
  }
}
