import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../coach/coverage.dart';

/// The "A coach built around you" step: one interview question, on how you
/// like to be coached, in the app's own card, with its choices and the Skip
/// button. A choice is picked and the coverage bar fills, then it starts
/// again (FR-ACC-08). Sample copy only, never anyone's answers.
///
/// With reduced motion on, it's the finished picture.
class InterviewAnimation extends StatefulWidget {
  const InterviewAnimation({super.key});

  @override
  State<InterviewAnimation> createState() => _InterviewAnimationState();
}

class _InterviewAnimationState extends State<InterviewAnimation>
    with SingleTickerProviderStateMixin {
  late final _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 3600),
  );

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (MediaQuery.disableAnimationsOf(context)) {
      _controller.stop();
      _controller.value = 0.8;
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
    final l10n = AppLocalizations.of(context);
    final choices = [
      l10n.tourCoachSampleGentle,
      l10n.tourCoachSampleBalanced,
      l10n.tourCoachSampleBlunt,
    ];
    final pick = choices.last;
    return ExcludeSemantics(
      child: SizedBox(
        width: 320,
        child: AnimatedBuilder(
          animation: _controller,
          builder: (context, _) {
            final t = _controller.value;
            // Pick one at 35%, fill coverage 40–70%, hold, fade 92–100%.
            final picked = t >= 0.35;
            final fill = TokenMotion.ease.transform(
              ((t - 0.4) / 0.3).clamp(0.0, 1.0),
            );
            final fade = 1 - ((t - 0.92) / 0.08).clamp(0.0, 1.0);
            return Opacity(
              opacity: fade,
              child: GlassCard(
                hero: true,
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    Row(
                      children: [
                        SizedBox(
                          width: 72,
                          child: CoverageBar((20 + 40 * fill).round()),
                        ),
                      ],
                    ),
                    const SizedBox(height: TokenSpace.s12),
                    SectionLabel(l10n.tourCoachSampleItem),
                    const SizedBox(height: TokenSpace.s8),
                    Text(l10n.tourCoachSampleQuestion, style: TokenText.title),
                    const SizedBox(height: TokenSpace.s12),
                    Wrap(
                      spacing: TokenSpace.s8,
                      children: [
                        for (final choice in choices)
                          ChoiceChip(
                            label: Text(choice),
                            selected: picked && choice == pick,
                            onSelected: (_) {},
                          ),
                      ],
                    ),
                    const SizedBox(height: TokenSpace.s12),
                    OutlinedButton.icon(
                      icon: const Icon(LucideIcons.skipForward),
                      label: Text(l10n.interviewSkip),
                      onPressed: () {},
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
