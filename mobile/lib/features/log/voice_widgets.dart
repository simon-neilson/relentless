import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import 'composer.dart';
import 'voice_session.dart';

/// The 44 px gradient mic in the composer (DESIGN.md §6, TypeOrTalkBar).
/// Tap to start and tap again to stop, or hold to talk and let go to stop
/// (FR-NLI-07).
class MicButton extends StatelessWidget {
  const MicButton({super.key, required this.session});

  final VoiceSession session;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ListenableBuilder(
      listenable: session,
      builder: (context, _) => RoundGradientButton(
        icon: session.listening ? LucideIcons.square : LucideIcons.mic,
        tooltip: session.listening ? l10n.logVoiceStop : l10n.logVoiceStart,
        onPressed: session.listening ? session.stop : session.start,
        onHoldStart: session.start,
        onHoldEnd: session.stop,
      ),
    );
  }
}

/// Shown above the composer while listening (DESIGN.md §6, ListeningPanel):
/// the LISTENING label, a gradient waveform, the live transcript and a
/// 56 px stop button. Afterwards it says if the phone couldn't listen.
class ListeningPanel extends StatelessWidget {
  const ListeningPanel({super.key, required this.session});

  final VoiceSession session;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ListenableBuilder(
      listenable: session,
      builder: (context, _) {
        final problem = session.problem;
        if (!session.listening && problem == null) {
          return const SizedBox.shrink();
        }
        return Padding(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            0,
          ),
          child: GlassCard(
            child: !session.listening
                ? Row(
                    children: [
                      Expanded(
                        child: ErrorMessage(switch (problem!) {
                          VoiceProblem.unavailable => l10n.logVoiceUnavailable,
                          VoiceProblem.failed => l10n.logVoiceFailed,
                        }),
                      ),
                      IconButton(
                        tooltip: MaterialLocalizations.of(context)
                            .closeButtonTooltip,
                        icon: const Icon(LucideIcons.x),
                        onPressed: session.dismissProblem,
                      ),
                    ],
                  )
                : Row(
                    children: [
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            SectionLabel(
                              l10n.logListening,
                              color: TokenColors.accentLight,
                            ),
                            const SizedBox(height: TokenSpace.s8),
                            _Waveform(level: session.level),
                            const SizedBox(height: TokenSpace.s8),
                            Semantics(
                              liveRegion: true,
                              child: Text(
                                session.words.isEmpty
                                    ? l10n.logListeningHint
                                    : session.words,
                                style: TokenText.body.copyWith(
                                  color: session.words.isEmpty
                                      ? TokenColors.textMuted
                                      : TokenColors.textPrimary,
                                ),
                              ),
                            ),
                          ],
                        ),
                      ),
                      const SizedBox(width: TokenSpace.s12),
                      RoundGradientButton(
                        icon: LucideIcons.square,
                        tooltip: l10n.logVoiceStop,
                        size: 56,
                        onPressed: session.stop,
                      ),
                    ],
                  ),
          ),
        );
      },
    );
  }
}

/// Bars that rise with the sound level, filled top to bottom with the brand
/// gradient (DESIGN.md §1).
class _Waveform extends StatelessWidget {
  const _Waveform({required this.level});

  final double level;

  static const _shape = [0.35, 0.6, 0.9, 0.7, 1.0, 0.55, 0.8, 0.45, 0.65, 0.3];

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      child: SizedBox(
        height: 28,
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.center,
          children: [
            for (final height in _shape)
              Padding(
                padding: const EdgeInsets.only(right: 4),
                child: AnimatedContainer(
                  duration: TokenMotion.fast,
                  width: 4,
                  height: 4 + 24 * height * (0.25 + 0.75 * level),
                  decoration: BoxDecoration(
                    borderRadius: BorderRadius.circular(2),
                    gradient: const LinearGradient(
                      begin: Alignment.topCenter,
                      end: Alignment.bottomCenter,
                      colors: TokenGradients.brandColors,
                      stops: TokenGradients.brandStops,
                    ),
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }
}
