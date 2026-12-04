import 'package:material_ui/material_ui.dart';

import '../l10n/app_localizations.dart';
import '../theme/tokens.g.dart';
import 'stuck_watch.dart';

/// Where a long task is up to, ready to show (NFR-UX-11, DESIGN.md §6
/// "Task progress").
///
/// [fraction] is how much of the whole task is done, from 0 to 1, or null when
/// nothing is known yet and the bar runs as a sweep. [step] and [steps] count
/// the task's steps from 1; [detail] counts the work within the step, such as
/// "Day 120 of 640".
class TaskStatus {
  const TaskStatus({
    required this.label,
    this.detail,
    this.fraction,
    this.step,
    this.steps,
    this.elapsed,
  });

  final String label;
  final String? detail;
  final double? fraction;
  final int? step;
  final int? steps;

  /// How long it has been running, shown once it's a few seconds so a step
  /// that can't be counted still visibly moves on.
  final Duration? elapsed;
}

/// A long task's progress: a pill bar over the `surface.track`, what it's
/// doing in plain words, then the step and the count within it (NFR-UX-11).
///
/// The bar moves smoothly between polls, and the words are a live region, so
/// a screen reader says each new step.
class TaskProgress extends StatelessWidget {
  const TaskProgress({super.key, required this.status});

  final TaskStatus status;

  static const double _barHeight = 8;

  /// Elapsed time is shown from this long, so quick steps don't flicker it.
  static const _showElapsedFrom = Duration(seconds: 3);

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final status = this.status;
    final fraction = status.fraction?.clamp(0.0, 1.0);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final elapsed = status.elapsed;
    final meta = [
      if (status.step case final step? when (status.steps ?? 0) > 1)
        l10n.taskStep(step, status.steps!),
      if (status.detail case final detail? when detail.isNotEmpty) detail,
      if (elapsed != null && elapsed >= _showElapsedFrom)
        l10n.taskElapsed(elapsed.inSeconds),
    ].join(' · ');

    Widget bar(double? value) => ClipRRect(
      borderRadius: BorderRadius.circular(TokenRadius.pill),
      child: LinearProgressIndicator(
        value: value,
        minHeight: _barHeight,
        backgroundColor: TokenColors.surfaceTrack,
        color: TokenColors.accentBlue,
      ),
    );

    // A long task still going after five minutes is reported (FR-ADM-15).
    return StuckWatch(
      what: 'task progress',
      after: const Duration(minutes: 5),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisSize: MainAxisSize.min,
        children: [
          Semantics(
            liveRegion: true,
            child: Text(status.label, style: TokenText.label),
          ),
          const SizedBox(height: TokenSpace.s8),
          Semantics(
            label: status.label,
            value: fraction == null
                ? null
                : l10n.taskPercent((fraction * 100).round()),
            child: ExcludeSemantics(
              child: fraction == null
                  ? bar(null)
                  : TweenAnimationBuilder<double>(
                      tween: Tween(end: fraction),
                      duration: MediaQuery.of(context).disableAnimations
                          ? Duration.zero
                          : TokenMotion.slow,
                      curve: TokenMotion.ease,
                      builder: (context, value, _) => bar(value),
                    ),
            ),
          ),
          if (meta.isNotEmpty) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(meta, style: muted),
          ],
        ],
      ),
    );
  }
}
