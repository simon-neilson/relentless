import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import 'coach_markdown.dart';
import 'coach_output_view.dart';
import 'coach_stream.dart';

export 'coach_markdown.dart' show PreviewMarker;
export 'coach_stream.dart' show CoachRun, coachStreamsProvider, follow;

/// A coaching run as it happens: the text streaming in (NFR-UX-02), then the
/// finished output, or why it stopped.
class LiveRun extends StatefulWidget {
  const LiveRun({
    super.key,
    required this.run,
    required this.onRetry,
    this.onFinished,
    this.onRefresh,
    this.previewBuilder,
  });

  final Stream<CoachRun> run;
  final VoidCallback onRetry;

  /// Called once, when the output is written.
  final VoidCallback? onFinished;

  /// Writes it again, offered once the written output is old (FR-COACH-01).
  final VoidCallback? onRefresh;

  /// Draws a setting change the coach offers, once the answer is written.
  final Widget Function(PreviewMarker preview)? previewBuilder;

  @override
  State<LiveRun> createState() => _LiveRunState();
}

class _LiveRunState extends State<LiveRun> {
  bool _told = false;

  /// A marker cut off mid-stream, such as `{{stat:s`, isn't shown yet.
  static final _partialMarker = RegExp(r'\{\{[^}]*$');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return StreamBuilder<CoachRun>(
      stream: widget.run,
      builder: (context, snapshot) {
        final run = snapshot.data ?? const CoachRun();
        if (run.output case final output?) {
          if (!_told) {
            _told = true;
            WidgetsBinding.instance.addPostFrameCallback(
              (_) => widget.onFinished?.call(),
            );
          }
          return CoachOutputView(
            output: output,
            onRefresh: widget.onRefresh,
            previewBuilder: widget.previewBuilder,
          );
        }
        if (run.failure != null || run.problem != null) {
          return Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              ErrorMessage(_why(run, l10n)),
              if (run.problem?.code != 'AI_CONSENT_NEEDED' &&
                  run.problem?.code != 'BUDGET_PAUSED')
                TextButton(
                  onPressed: widget.onRetry,
                  child: Text(l10n.tryAgain),
                ),
            ],
          );
        }
        final text = run.text.replaceFirst(_partialMarker, '');
        return Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Semantics(
              liveRegion: true,
              child: Row(
                children: [
                  const SizedBox.square(
                    dimension: 16,
                    child: CircularProgressIndicator(strokeWidth: 2),
                  ),
                  const SizedBox(width: TokenSpace.s8),
                  Text(
                    _phase(run.phase, l10n),
                    style: TokenText.bodyS.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                ],
              ),
            ),
            if (text.isNotEmpty) ...[
              const SizedBox(height: TokenSpace.s12),
              CoachMarkdown(
                text,
                chartBuilder: (chart) => ChartEmbed(chart: chart),
              ),
            ],
          ],
        );
      },
    );
  }

  static String _phase(String? phase, AppLocalizations l10n) => switch (phase) {
    'CHECKING_DATA' => l10n.coachPhaseData,
    'REVISING' => l10n.coachPhaseRevising,
    _ => l10n.coachPhaseThinking,
  };

  static String _why(CoachRun run, AppLocalizations l10n) {
    if (run.failure case final failure?) {
      return failure.message.isEmpty ? l10n.coachFailed : failure.message;
    }
    return switch (run.problem?.code) {
      'AI_CONSENT_NEEDED' => l10n.coachNeedsConsent,
      'BUDGET_PAUSED' => run.problem?.detail ?? l10n.coachFailed,
      'ALREADY_GENERATING' => l10n.coachBusy,
      'OFFLINE' => l10n.errorOffline,
      _ => run.problem?.detail ?? l10n.coachFailed,
    };
  }
}
