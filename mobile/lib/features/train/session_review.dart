import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../coaching/coach_data.dart';
import '../coaching/coach_output_view.dart';
import '../coaching/live_run.dart';

/// The coach's review of a gym session, on its summary (FR-TRN-13,
/// FR-COACH-03).
///
/// Straight after finishing ([justFinished]) the coach starts at once and the
/// review streams in (NFR-UX-02). If the session finished with no connection
/// ([onPhone]) it starts once the session reaches the server. The server keeps
/// writing if the screen closes, and sends a review it already has straight
/// back, so opening the summary again costs nothing.
///
/// Opened later, from Sessions, it shows the review the coach already wrote,
/// or offers to ask for one, so looking at an old session doesn't spend AI.
class SessionReview extends ConsumerStatefulWidget {
  const SessionReview({
    super.key,
    required this.sessionId,
    required this.justFinished,
    required this.onPhone,
  });

  final String sessionId;

  /// Opened as the session finished, not from Sessions.
  final bool justFinished;

  /// Finished with no connection and still waiting to sync (FR-TRN-15).
  final bool onPhone;

  @override
  ConsumerState<SessionReview> createState() => _SessionReviewState();
}

class _SessionReviewState extends ConsumerState<SessionReview>
    with AutomaticKeepAliveClientMixin {
  Stream<CoachRun>? _run;

  // The summary is a list: scrolling the review out of view mustn't drop the
  // run and ask the coach a second time.
  @override
  bool get wantKeepAlive => _run != null;

  @override
  void initState() {
    super.initState();
    if (widget.justFinished && !widget.onPhone) _run = _start();
  }

  @override
  void didUpdateWidget(SessionReview old) {
    super.didUpdateWidget(old);
    // Synced: the server has the session now, so the coach can review it.
    if (widget.justFinished && old.onPhone && !widget.onPhone && _run == null) {
      _run = _start();
      updateKeepAlive();
    }
  }

  Stream<CoachRun> _start() =>
      follow(ref.read(coachStreamsProvider).sessionReview(widget.sessionId))
          .asBroadcastStream();

  void _ask() {
    setState(() => _run = _start());
    updateKeepAlive();
  }

  @override
  Widget build(BuildContext context) {
    super.build(context);
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    if (_run case final run?) {
      return LiveRun(
        key: ObjectKey(run),
        run: run,
        onRetry: _ask,
        onFinished: () =>
            ref.invalidate(sessionReviewProvider(widget.sessionId)),
      );
    }
    if (widget.onPhone) {
      return Text(l10n.trainReviewWhenOnline, style: muted);
    }
    final ask = Align(
      alignment: Alignment.centerLeft,
      child: TextButton.icon(
        onPressed: _ask,
        icon: const Icon(LucideIcons.sparkles, size: 18),
        label: Text(l10n.trainReviewAsk),
      ),
    );
    return switch (ref.watch(sessionReviewProvider(widget.sessionId))) {
      AsyncData(value: final output?) => CoachOutputView(output: output),
      AsyncData() || AsyncError() => ask,
      _ => const Padding(
        padding: EdgeInsets.symmetric(vertical: TokenSpace.s8),
        child: Center(
          child: SizedBox.square(
            dimension: 16,
            child: CircularProgressIndicator(strokeWidth: 2),
          ),
        ),
      ),
    };
  }
}
