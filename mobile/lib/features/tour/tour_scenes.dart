import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/section_label.dart';

/// The tour's scenes for sets, the watch, food, the coach and the week
/// (FR-ACC-08, D81): the app's own cards with sample figures, never
/// anyone's own, each part coming in one after another, then holding.

/// Shows [children] one after another, each fading and rising into place,
/// holds the whole picture, then fades and starts again. With reduced
/// motion on, it's the finished picture, still.
class TourReveal extends StatefulWidget {
  const TourReveal({super.key, required this.children});

  final List<Widget> children;

  @override
  State<TourReveal> createState() => _TourRevealState();
}

class _TourRevealState extends State<TourReveal>
    with SingleTickerProviderStateMixin {
  static const _each = 600;
  static const _hold = 2800;

  late final _controller = AnimationController(
    vsync: this,
    duration: Duration(milliseconds: _each * widget.children.length + _hold),
  );

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (MediaQuery.disableAnimationsOf(context)) {
      _controller.stop();
      _controller.value = 0.85;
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
    final total = _controller.duration!.inMilliseconds;
    return ExcludeSemantics(
      child: IgnorePointer(
        // Shrinks to fit the step's space, with large text too.
        child: FittedBox(
          fit: BoxFit.scaleDown,
          child: SizedBox(
            width: 320,
            child: AnimatedBuilder(
              animation: _controller,
              builder: (context, _) {
                final t = _controller.value;
                final fade = 1 - ((t - 0.94) / 0.06).clamp(0.0, 1.0);
                return Opacity(
                  opacity: fade,
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      for (final (i, child) in widget.children.indexed)
                        _shown(
                          child,
                          _phase(t, i * _each / total, _each, total),
                        ),
                    ],
                  ),
                );
              },
            ),
          ),
        ),
      ),
    );
  }

  static double _phase(double t, double from, int each, int total) =>
      TokenMotion.ease.transform(((t - from) / (each / total)).clamp(0.0, 1.0));

  static Widget _shown(Widget child, double shown) => Opacity(
    opacity: shown,
    child: Transform.translate(
      offset: Offset(0, 10 * (1 - shown)),
      child: Padding(
        padding: const EdgeInsets.only(bottom: TokenSpace.s8),
        child: child,
      ),
    ),
  );
}

final _muted = TokenText.caption.copyWith(color: TokenColors.textMuted);

/// A small rounded figure, like a logged set or a food's macro.
class _Pill extends StatelessWidget {
  const _Pill(this.text, {this.selected = false});

  final String text;
  final bool selected;

  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.symmetric(
      horizontal: TokenSpace.s12,
      vertical: TokenSpace.s8,
    ),
    decoration: BoxDecoration(
      color: selected ? TokenColors.selectedFill : TokenColors.surfacePill,
      borderRadius: BorderRadius.circular(TokenRadius.tile),
      border: Border.all(
        color: selected ? TokenColors.selectedBorder : TokenColors.borderGlass,
      ),
    ),
    child: Text(text, style: TokenText.label),
  );
}

/// A line the person said, as Log shows it.
class _Said extends StatelessWidget {
  const _Said(this.text, {this.icon});

  final String text;
  final IconData? icon;

  @override
  Widget build(BuildContext context) => Align(
    alignment: Alignment.centerRight,
    child: Container(
      constraints: const BoxConstraints(maxWidth: 260),
      padding: const EdgeInsets.symmetric(
        horizontal: TokenSpace.s12,
        vertical: TokenSpace.s8,
      ),
      decoration: BoxDecoration(
        color: TokenColors.userBubbleFill,
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        border: Border.all(color: TokenColors.userBubbleBorder),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (icon != null) ...[
            Icon(icon, size: 16, color: TokenColors.accentLight),
            const SizedBox(width: TokenSpace.s8),
          ],
          Flexible(child: Text(text, style: TokenText.bodyS)),
        ],
      ),
    ),
  );
}

/// Step 4: What's coming in, each metric ticking in as the first sync runs
/// (FR-MET-05).
class DevicesScene extends StatelessWidget {
  const DevicesScene({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    Widget row(String name, String figure) => Row(
      children: [
        const Icon(
          LucideIcons.circleCheck,
          size: 16,
          color: TokenColors.statusGood,
        ),
        const SizedBox(width: TokenSpace.s8),
        Expanded(child: Text(name, style: TokenText.bodyS)),
        Text(figure, style: _muted),
      ],
    );
    return TourReveal(
      children: [
        SectionLabel(l10n.whatsComingInTitle),
        row(l10n.tourDevicesSteps, l10n.tourDevicesStepsSample),
        row(l10n.tourDevicesWorkouts, l10n.tourDevicesWorkoutsSample),
        row(l10n.tourDevicesSleep, l10n.tourDevicesSleepSample),
        row(l10n.tourDevicesHeart, l10n.tourDevicesHeartSample),
        row(l10n.tourDevicesWeight, l10n.tourDevicesWeightSample),
      ],
    );
  }
}

/// Step 5: a live set with last time's figures and the reps to beat, Done
/// starting the rest, then the sets logged so far (FR-TRN-27, FR-TRN-34).
class SetsScene extends StatelessWidget {
  const SetsScene({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    Widget figure(String text) => Expanded(
      child: Container(
        height: 44,
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: TokenColors.surfacePill,
          borderRadius: BorderRadius.circular(TokenRadius.tile),
          border: Border.all(color: TokenColors.borderGlass),
        ),
        child: Text(text, style: TokenText.title),
      ),
    );
    return TourReveal(
      children: [
        GlassCard(
          hero: true,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Expanded(
                    child: Text(l10n.tourSetsExercise, style: TokenText.title),
                  ),
                  Text(l10n.tourSetsSetOf, style: _muted),
                ],
              ),
              Text(l10n.tourSetsLastTime, style: _muted),
              const SizedBox(height: TokenSpace.s12),
              Row(
                children: [
                  figure(l10n.tourSetsWeight),
                  const SizedBox(width: TokenSpace.s8),
                  figure(l10n.tourSetsReps),
                ],
              ),
            ],
          ),
        ),
        GradientButton(label: l10n.tourSetsDone, onPressed: () {}),
        Wrap(
          spacing: TokenSpace.s8,
          children: [
            _Pill(l10n.tourSetsLogged),
            _Pill(l10n.tourSetsLogged),
            _Pill(l10n.tourSetsLogged, selected: true),
          ],
        ),
      ],
    );
  }
}

/// Step 6: the watch app's set, round, with the heart rate under it
/// (FR-WATCH-03).
class WatchScene extends StatelessWidget {
  const WatchScene({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return TourReveal(
      children: [
        Center(
          child: Container(
            width: 190,
            height: 190,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              color: TokenColors.bgDeep,
              border: Border.all(color: TokenColors.surfaceTrack, width: 8),
            ),
            child: Column(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                Text(l10n.tourWatchSet, style: _muted),
                const SizedBox(height: TokenSpace.s4),
                Text(l10n.tourWatchFigure, style: TokenText.displayM),
                Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    const Icon(
                      LucideIcons.heart,
                      size: 12,
                      color: TokenColors.accentLight,
                    ),
                    const SizedBox(width: TokenSpace.s4),
                    Text(l10n.tourWatchHeart, style: _muted),
                  ],
                ),
                const SizedBox(height: TokenSpace.s8),
                SizedBox(
                  width: 110,
                  child: GradientButton(
                    label: l10n.tourWatchDone,
                    onPressed: () {},
                  ),
                ),
              ],
            ),
          ),
        ),
      ],
    );
  }
}

/// Step 7: a photo and a line become a food entry with its figures, then
/// calories left moves (§4.4, FR-TRD-07).
class FoodScene extends StatelessWidget {
  const FoodScene({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return TourReveal(
      children: [
        _Said(l10n.tourFoodSaid, icon: LucideIcons.camera),
        GlassCard(
          child: Row(
            children: [
              const Icon(
                LucideIcons.circleCheck,
                size: 18,
                color: TokenColors.statusGood,
              ),
              const SizedBox(width: TokenSpace.s8),
              Expanded(child: Text(l10n.tourFoodEntry, style: TokenText.title)),
              Text(l10n.tourFoodFigures, style: _muted),
            ],
          ),
        ),
        GlassCard(
          hero: true,
          child: Row(
            children: [
              const SizedBox.square(
                dimension: 40,
                child: CircularProgressIndicator(
                  value: 0.62,
                  strokeWidth: 6,
                  color: TokenColors.accentLight,
                  backgroundColor: TokenColors.surfaceTrack,
                ),
              ),
              const SizedBox(width: TokenSpace.s12),
              Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(l10n.tourFoodLeft, style: TokenText.title),
                  Text(l10n.tourFoodLeftFor, style: _muted),
                ],
              ),
            ],
          ),
        ),
      ],
    );
  }
}

/// Step 8: the morning briefing's one thing to do, then a training plan
/// started from a question answered with a tap (FR-COACH, FR-TRN-31).
class CoachScene extends StatelessWidget {
  const CoachScene({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return TourReveal(
      children: [
        GlassCard(
          hero: true,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SectionLabel(l10n.tourCoachBriefingLabel),
              const SizedBox(height: TokenSpace.s4),
              Text(l10n.tourCoachBriefing, style: TokenText.bodyS),
            ],
          ),
        ),
        _Said(l10n.tourCoachAsk),
        GlassCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(l10n.tourCoachQuestion, style: _muted),
              const SizedBox(height: TokenSpace.s8),
              const Row(
                children: [
                  _Pill('3'),
                  SizedBox(width: TokenSpace.s8),
                  _Pill('4', selected: true),
                  SizedBox(width: TokenSpace.s8),
                  _Pill('5'),
                ],
              ),
            ],
          ),
        ),
      ],
    );
  }
}

/// Step 9: the week's recap, its cards coming in one at a time
/// (FR-COACH-11).
class WeekScene extends StatelessWidget {
  const WeekScene({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    Widget card(String figure, String note, {bool hero = false}) => GlassCard(
      hero: hero,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(figure, style: TokenText.displayM),
          Text(note, style: _muted),
        ],
      ),
    );
    return TourReveal(
      children: [
        SectionLabel(l10n.tourWeekLabel),
        card(l10n.tourWeekSessions, l10n.tourWeekSessionsNote, hero: true),
        Row(
          children: [
            Expanded(child: card(l10n.tourWeekLift, l10n.tourWeekLiftNote)),
            const SizedBox(width: TokenSpace.s8),
            Expanded(child: card(l10n.tourWeekWeight, l10n.tourWeekWeightNote)),
          ],
        ),
      ],
    );
  }
}
