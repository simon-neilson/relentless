import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/goal_ring.dart';
import '../../ui/moments.dart';
import '../../ui/motion.dart';
import 'goals_card.dart';
import 'goals_line.dart';

/// The top of Today (DESIGN.md §6 `GoalHero`, SPEC FR-GOAL-05, FR-GOAL-13):
/// the goal ring beside how many goals are on track, in Display Hero, and
/// Today's line under a hairline. On the day's first open the ring fills one
/// segment after another, the count counts up and a light sweeps across;
/// after that a change moves from what it showed.
class GoalHero extends StatelessWidget {
  const GoalHero({
    super.key,
    required this.goals,
    this.line,
    this.isToday = true,
    this.reveal = false,
  });

  final List<GoalProgress> goals;
  final TodayLine? line;

  /// Says "today" under the count; an earlier day leaves it out.
  final bool isToday;

  /// Plays the first-open entrance.
  final bool reveal;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final total = goals.length;
    final good = goals.where((g) => goalIsGood(g.status)).length;
    final said = goalsLineSpan(l10n, line, goals: goals);
    final heroStyle = TokenText.displayHero.copyWith(
      color: TokenColors.textPrimary,
      height: 1,
    );
    return LightSweep(
      play: reveal,
      delay: const Duration(milliseconds: 500),
      borderRadius: BorderRadius.circular(TokenRadius.card),
      child: GlassCard(
        key: const ValueKey('goalHero'),
        hero: true,
        tint: true,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                GoalRing(
                  reveal: reveal,
                  semanticsLabel: l10n.goalHeroA11y(good, total),
                  onClosed: Haptics.tick,
                  segments: [
                    for (final g in goals)
                      GoalRingSegment(
                        progress: (g.progress ?? 0).toDouble(),
                        colour: goalStatusColour(g.status, g.severity),
                      ),
                  ],
                  center: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text(
                        l10n.goalHeroRing(good, total),
                        style: TokenText.displayL.copyWith(height: 1),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        l10n.goalHeroRingOnTrack,
                        style: TokenText.caption.copyWith(
                          color: TokenColors.textMuted,
                          fontSize: 11,
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(width: TokenSpace.s16),
                Expanded(
                  // The ring says it for screen readers.
                  child: ExcludeSemantics(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        FittedBox(
                          fit: BoxFit.scaleDown,
                          alignment: Alignment.centerLeft,
                          child: AnimatedFigure(
                            key: const ValueKey('goalHeroCount'),
                            value: good,
                            revealFrom: reveal ? 0 : null,
                            format: (v) => l10n.goalHeroCount(v.round(), total),
                            style: heroStyle,
                          ),
                        ),
                        const SizedBox(height: TokenSpace.s4),
                        Text(
                          isToday
                              ? l10n.goalHeroCaptionToday(total)
                              : l10n.goalHeroCaption(total),
                          style: TokenText.bodyS.copyWith(
                            color: TokenColors.textMuted,
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
              ],
            ),
            // INTEGRATION(goals): each figure in the line opens its Show the
            // working (FR-GOAL-13, FR-TRD-06) once goals have their sheet.
            if (said != null) ...[
              const SizedBox(height: TokenSpace.s16),
              Container(
                height: 1,
                color: TokenColors.borderGlass.withValues(alpha: 0.55),
              ),
              const SizedBox(height: TokenSpace.s14),
              Text.rich(
                said,
                key: const ValueKey('goalsLine'),
                style: TokenText.body.copyWith(height: 1.45),
              ),
            ],
          ],
        ),
      ),
    );
  }
}
