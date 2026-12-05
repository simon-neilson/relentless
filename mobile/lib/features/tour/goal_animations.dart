import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../stats/stats_format.dart';
import '../today/goals_card.dart';

/// Loops [controller], or holds it at [still] when reduced motion is on.
void _loopUnlessStill(
  BuildContext context,
  AnimationController controller,
  double still,
) {
  if (MediaQuery.disableAnimationsOf(context)) {
    controller.stop();
    controller.value = still;
  } else if (!controller.isAnimating) {
    controller.repeat();
  }
}

/// How far through [from]..[to] the loop is at [t], eased, 0 to 1.
double _phase(double t, double from, double to) =>
    TokenMotion.ease.transform(((t - from) / (to - from)).clamp(0.0, 1.0));

/// Step 3, "Goals from your own numbers": a goal's card fills in where you
/// are now from your history, then a target is chosen (FR-ACC-08,
/// FR-GOAL-14). Sample figures only, never anyone's own.
///
/// With reduced motion on, it's the finished picture.
class GoalStartAnimation extends StatefulWidget {
  const GoalStartAnimation({super.key});

  @override
  State<GoalStartAnimation> createState() => _GoalStartAnimationState();
}

class _GoalStartAnimationState extends State<GoalStartAnimation>
    with SingleTickerProviderStateMixin {
  late final _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 4000),
  );

  static const _now = 6240;
  static const _targets = [7000, 8000, 10000];
  static const _chosen = 8000;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _loopUnlessStill(context, _controller, 0.8);
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ExcludeSemantics(
      child: SizedBox(
        width: 320,
        child: AnimatedBuilder(
          animation: _controller,
          builder: (context, _) {
            final t = _controller.value;
            // Count up 10–40%, show the targets 50–60%, choose one at 65%,
            // hold, fade 92–100%.
            final now = (_now * _phase(t, 0.1, 0.4)).round();
            final targets = _phase(t, 0.5, 0.6);
            final chosen = t >= 0.65;
            final fade = 1 - ((t - 0.92) / 0.08).clamp(0.0, 1.0);
            return Opacity(
              opacity: fade,
              child: GlassCard(
                hero: true,
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(l10n.tourGoalSampleWalk, style: TokenText.title),
                    const SizedBox(height: TokenSpace.s12),
                    SectionLabel(l10n.tourGoalNowLabel),
                    const SizedBox(height: TokenSpace.s4),
                    Text(
                      l10n.tourGoalNowFigure(StatsFormat.whole(now)),
                      style: TokenText.displayM,
                    ),
                    Text(
                      l10n.tourGoalNowFrom,
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                    const SizedBox(height: TokenSpace.s16),
                    Opacity(
                      opacity: targets,
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          SectionLabel(l10n.tourGoalTargetLabel),
                          const SizedBox(height: TokenSpace.s8),
                          Wrap(
                            spacing: TokenSpace.s8,
                            children: [
                              for (final target in _targets)
                                ChoiceChip(
                                  label: Text(StatsFormat.whole(target)),
                                  selected: chosen && target == _chosen,
                                  onSelected: (_) {},
                                ),
                            ],
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            );
          },
        ),
      ),
    );
  }
}

/// Step 4, "Are you getting there?": Today's goal rows, the first moving
/// from Behind to On track as the day's steps come in (FR-ACC-08,
/// FR-GOAL-05). The app's own rows, fed sample goals, never anyone's own.
///
/// With reduced motion on, it's the finished picture.
class GoalProgressAnimation extends StatefulWidget {
  const GoalProgressAnimation({super.key});

  @override
  State<GoalProgressAnimation> createState() => _GoalProgressAnimationState();
}

class _GoalProgressAnimationState extends State<GoalProgressAnimation>
    with SingleTickerProviderStateMixin {
  late final _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 4000),
  );

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _loopUnlessStill(context, _controller, 0.8);
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ExcludeSemantics(
      child: IgnorePointer(
        child: SizedBox(
          width: 320,
          child: AnimatedBuilder(
            animation: _controller,
            builder: (context, _) {
              final t = _controller.value;
              // Behind until 40%, then on track; hold, fade 92–100%.
              final caughtUp = t >= 0.4;
              final fade = 1 - ((t - 0.92) / 0.08).clamp(0.0, 1.0);
              final walk = GoalProgress(
                actions: const [],
                canBreakDown: false,
                comparator: GoalProgressComparator.atLeast,
                history: const [],
                id: '',
                kind: GoalProgressKind.measured,
                onDeficit: false,
                parts: const [],
                periodFrom: '',
                periodTo: '',
                sectionId: '',
                severity: 0,
                showOnToday: false,
                streak: 0,
                summary: '',
                name: l10n.tourGoalSampleWalk,
                metric: 'activity.steps',
                cadence: GoalProgressCadence.daily,
                unit: 'steps',
                target: 8000,
                value: caughtUp ? 8310 : 5120,
                progress: caughtUp ? 1 : 0.64,
                status: caughtUp
                    ? GoalProgressStatus.onTrack
                    : GoalProgressStatus.behind,
              );
              final sleep = GoalProgress(
                actions: const [],
                canBreakDown: false,
                comparator: GoalProgressComparator.atLeast,
                history: const [],
                id: '',
                kind: GoalProgressKind.measured,
                onDeficit: false,
                parts: const [],
                periodFrom: '',
                periodTo: '',
                sectionId: '',
                severity: 0,
                showOnToday: false,
                streak: 0,
                summary: '',
                name: l10n.tourGoalSampleSleep,
                metric: 'sleep.duration',
                cadence: GoalProgressCadence.weekly,
                unit: 'days',
                target: 7,
                value: 5,
                progress: 5 / 7,
                status: GoalProgressStatus.onTrack,
              );
              return Opacity(
                opacity: fade,
                child: GlassCard(
                  hero: true,
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      SectionLabel(l10n.tourGoalsCardLabel),
                      const SizedBox(height: TokenSpace.s4),
                      GoalRow(
                        key: const ValueKey('tourWalk'),
                        goal: walk,
                        date: '',
                        compact: true,
                      ),
                      const SizedBox(height: TokenSpace.s4),
                      GoalRow(
                        key: const ValueKey('tourSleep'),
                        goal: sleep,
                        date: '',
                        compact: true,
                      ),
                    ],
                  ),
                ),
              );
            },
          ),
        ),
      ),
    );
  }
}
