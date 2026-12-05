import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import 'coach_data.dart';
import 'coach_output_view.dart';
import 'live_run.dart';
import '../../ui/slow_load_note.dart';

/// One stored output: a review or an answer, read again.
class OutputScreen extends ConsumerWidget {
  const OutputScreen({super.key, required this.kind, required this.id});

  final OutputKind kind;
  final String id;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final output = ref.watch(coachOutputProvider((kind, id)));
    return _Page(
      title: switch (kind) {
        OutputKind.briefing => l10n.coachBriefingTitle,
        OutputKind.review => l10n.coachReviewTitle,
        OutputKind.answer => l10n.coachAskTitle,
      },
      child: switch (output) {
        AsyncData(:final value) => Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            if (value.question case final question?) ...[
              Text(question, style: TokenText.title),
              const SizedBox(height: TokenSpace.s12),
            ],
            CoachOutputView(output: value),
          ],
        ),
        AsyncError(:final error) => Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            ErrorMessage(ApiProblem.from(error).message(l10n)),
            TextButton(
              onPressed: () => ref.invalidate(coachOutputProvider((kind, id))),
              child: Text(l10n.tryAgain),
            ),
          ],
        ),
        _ => const LoadingCentre(),
      },
    );
  }
}

/// Writes the weekly review of the last full week (FR-COACH-04), or shows the
/// one already written.
class WeeklyReviewScreen extends ConsumerStatefulWidget {
  const WeeklyReviewScreen({super.key});

  @override
  ConsumerState<WeeklyReviewScreen> createState() => _WeeklyReviewScreenState();
}

class _WeeklyReviewScreenState extends ConsumerState<WeeklyReviewScreen> {
  late Stream<CoachRun> _run = _start();

  Stream<CoachRun> _start() =>
      follow(ref.read(coachStreamsProvider).weeklyReview()).asBroadcastStream();

  @override
  Widget build(BuildContext context) {
    return _Page(
      title: AppLocalizations.of(context).coachWeeklyTitle,
      child: LiveRun(
        key: ObjectKey(_run),
        run: _run,
        onRetry: () => setState(() => _run = _start()),
        onFinished: () => ref.invalidate(weeklyReviewsProvider),
      ),
    );
  }
}

class _Page extends StatelessWidget {
  const _Page({required this.title, required this.child});

  final String title;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(backgroundColor: Colors.transparent, title: Text(title)),
        body: SafeArea(
          top: false,
          child: ListView(
            padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
            children: [GlassCard(hero: true, child: child)],
          ),
        ),
      ),
    );
  }
}
