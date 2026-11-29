import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';
import 'package:share_plus/share_plus.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/gradient_button.dart';
import '../../ui/gradient_text.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../coaching/live_run.dart';
import 'train_format.dart';
import 'training_providers.dart';

/// The finished session (FR-TRN-13, FR-TRN-14): volume against last time,
/// duration, sets and calories, each exercise against last time, the
/// personal records, and the coach's review (FR-COACH-03).
class SessionSummaryScreen extends ConsumerWidget {
  const SessionSummaryScreen({super.key, required this.workoutId});

  final String workoutId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final workout = ref.watch(workoutProvider(workoutId));
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        body: SafeArea(
          child: switch (workout) {
            AsyncData(:final value) when value.summary != null => _Summary(
              workout: value,
            ),
            AsyncError(:final error) => Padding(
              padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
              child: Column(
                children: [
                  ErrorMessage(ApiProblem.from(error).message(l10n)),
                  TextButton(
                    onPressed: () => ref.invalidate(workoutProvider(workoutId)),
                    child: Text(l10n.tryAgain),
                  ),
                ],
              ),
            ),
            _ => const Center(child: CircularProgressIndicator()),
          },
        ),
      ),
    );
  }
}

class _Summary extends StatelessWidget {
  const _Summary({required this.workout});

  final WorkoutView workout;

  String _shareText(AppLocalizations l10n) {
    final s = workout.summary!;
    final lines = [
      _title(l10n),
      '${TrainFormat.volume(workout.volume)} kg'
          '${s.percentChange == null ? '' : ' (${TrainFormat.percent(s.percentChange)})'}',
      for (final e in s.byExercise ?? const <ExerciseTotal>[])
        '${e.name}: ${TrainFormat.volume(e.volume)}'
            '${e.percentChange == null ? '' : ' ${TrainFormat.percent(e.percentChange)}'}',
    ];
    return lines.join('\n');
  }

  String _title(AppLocalizations l10n) => workout.weekNo == null
      ? workout.name ?? ''
      : l10n.trainWeekSession(workout.weekNo!, workout.name ?? '');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final s = workout.summary!;
    final start = workout.startedAt!.toLocal();
    final end = (workout.endedAt ?? workout.startedAt!).toLocal();
    final time = DateFormat('h:mm');
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final previous = workout.previousVolume;
    final beat = workout.beatPrevious == true;
    return Column(
      children: [
        Expanded(
          child: ListView(
            padding: const EdgeInsets.fromLTRB(16, 20, 16, 16),
            children: [
              SectionLabel(l10n.trainSessionComplete),
              const SizedBox(height: 2),
              Semantics(
                header: true,
                child: Text(
                  _title(l10n),
                  style: TokenText.displayL.copyWith(fontSize: 26),
                ),
              ),
              Text(
                '${DateFormat('EEE d MMM').format(start)} · ${time.format(start)} – '
                '${time.format(end)} ${DateFormat('a').format(end).toLowerCase()}',
                style: muted,
              ),
              const SizedBox(height: 12),
              Container(
                padding: const EdgeInsets.all(16),
                decoration: BoxDecoration(
                  color: TokenColors.surfaceGlass,
                  borderRadius: BorderRadius.circular(TokenRadius.card),
                  border: Border.all(color: TokenColors.borderGlass),
                  boxShadow: const [TokenGlow.card],
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    if (previous != null)
                      beat
                          ? GradientText(
                              l10n.trainBeatLastWeek,
                              style: TokenText.bodyS.copyWith(
                                fontWeight: FontWeight.w600,
                              ),
                            )
                          : Text(l10n.trainShortOfLastWeek, style: muted),
                    const SizedBox(height: 10),
                    Row(
                      crossAxisAlignment: CrossAxisAlignment.end,
                      children: [
                        Expanded(
                          child: Text.rich(
                            TextSpan(
                              text: TrainFormat.volume(workout.volume),
                              style: TokenText.displayXL.copyWith(fontSize: 40),
                              children: [
                                TextSpan(
                                  text: ' ${l10n.trainKg}',
                                  style: TokenText.body.copyWith(
                                    color: TokenColors.textMuted,
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ),
                        if (s.percentChange != null)
                          Container(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 12,
                              vertical: 6,
                            ),
                            decoration: BoxDecoration(
                              color: TokenColors.accentLight,
                              borderRadius: BorderRadius.circular(14),
                            ),
                            child: Text(
                              TrainFormat.percent(s.percentChange),
                              style: TokenText.bodyS.copyWith(
                                fontWeight: FontWeight.w700,
                                color: TokenColors.textOnGradient,
                              ),
                            ),
                          ),
                      ],
                    ),
                    if (previous != null && previous > 0) ...[
                      const SizedBox(height: 10),
                      _TargetBar(
                        share: ((workout.volume ?? 0) / previous).toDouble(),
                      ),
                      const SizedBox(height: 8),
                      Text(
                        workout.weekNo != null && workout.weekNo! > 1
                            ? l10n.trainLastSessionWeek(
                                workout.name ?? '',
                                workout.weekNo! - 1,
                                TrainFormat.volume(previous),
                              )
                            : l10n.trainLastSession(
                                workout.name ?? '',
                                TrainFormat.volume(previous),
                              ),
                        style: TokenText.caption.copyWith(
                          fontSize: 12,
                          color: TokenColors.textMuted,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
              const SizedBox(height: 12),
              Row(
                children: [
                  _Tile(
                    label: l10n.trainDuration,
                    value: l10n.trainMinutes(s.durationMinutes ?? 0),
                  ),
                  const SizedBox(width: 8),
                  _Tile(label: l10n.trainSets, value: '${s.sets ?? 0}'),
                  const SizedBox(width: 8),
                  _Tile(
                    label: l10n.trainActive,
                    value: s.activeKcal == null
                        ? '–'
                        : l10n.trainKcal(s.activeKcal!),
                  ),
                ],
              ),
              const SizedBox(height: 12),
              _Card(
                label: l10n.trainByExercise,
                children: [
                  for (final e in s.byExercise ?? const <ExerciseTotal>[])
                    Padding(
                      padding: const EdgeInsets.only(top: 6),
                      child: Row(
                        children: [
                          Expanded(
                            child: Text(
                              e.name ?? '',
                              style: TokenText.bodyS.copyWith(fontSize: 13),
                            ),
                          ),
                          Text.rich(
                            TextSpan(
                              text: TrainFormat.volume(e.volume),
                              style: TokenText.bodyS.copyWith(fontSize: 13),
                              children: [
                                if (e.percentChange != null)
                                  TextSpan(
                                    text:
                                        '  ${TrainFormat.percent(e.percentChange)}',
                                    style: TextStyle(
                                      fontWeight: FontWeight.w700,
                                      color: e.percentChange! >= 0
                                          ? TokenColors.accentLight
                                          : TokenColors.statusWarning,
                                    ),
                                  ),
                              ],
                            ),
                          ),
                        ],
                      ),
                    ),
                ],
              ),
              if ((s.records ?? const []).isNotEmpty) ...[
                const SizedBox(height: 12),
                _Card(
                  label: l10n.trainRecords(s.records!.length),
                  children: [
                    for (final r in s.records!)
                      Padding(
                        padding: const EdgeInsets.only(top: 8),
                        child: Row(
                          children: [
                            Container(
                              width: 28,
                              height: 28,
                              decoration: const BoxDecoration(
                                shape: BoxShape.circle,
                                gradient: LinearGradient(
                                  begin: Alignment.topLeft,
                                  end: Alignment.bottomRight,
                                  colors: TokenGradients.brandColors,
                                  stops: TokenGradients.brandStops,
                                ),
                              ),
                              child: const Icon(
                                LucideIcons.trophy,
                                size: 14,
                                color: TokenColors.textOnGradient,
                              ),
                            ),
                            const SizedBox(width: 10),
                            Expanded(
                              child: Text(
                                recordText(l10n, r, workout),
                                style: TokenText.bodyS.copyWith(
                                  fontSize: 13,
                                  height: 1.35,
                                ),
                              ),
                            ),
                          ],
                        ),
                      ),
                  ],
                ),
              ],
              if (s.activeKcal != null) ...[
                const SizedBox(height: 12),
                Row(
                  children: [
                    const Icon(
                      LucideIcons.check,
                      size: 16,
                      color: TokenColors.accentLight,
                    ),
                    const SizedBox(width: 8),
                    Expanded(
                      child: Text(
                        switch (s.kcalSource?.value) {
                          'WATCH' => l10n.trainKcalFromWatch(s.activeKcal!),
                          'LEARNED' => l10n.trainKcalLearned(s.activeKcal!),
                          _ => l10n.trainKcalEstimated(s.activeKcal!),
                        },
                        style: TokenText.caption.copyWith(
                          fontSize: 12,
                          color: TokenColors.textMuted,
                        ),
                      ),
                    ),
                  ],
                ),
              ],
              if (s.blockComplete == true) ...[
                const SizedBox(height: 12),
                Text(
                  l10n.trainBlockComplete,
                  style: TokenText.bodyS.copyWith(
                    color: TokenColors.accentLight,
                  ),
                ),
              ],
              if (workout.id case final id?) ...[
                const SizedBox(height: 12),
                _SessionReview(workoutId: id),
              ],
            ],
          ),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 0, 16, 20),
          child: Row(
            children: [
              SizedBox(
                height: 52,
                child: OutlinedButton.icon(
                  icon: const Icon(LucideIcons.share, size: 16),
                  label: Text(l10n.trainShare),
                  onPressed: () => SharePlus.instance.share(
                    ShareParams(text: _shareText(l10n)),
                  ),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: GradientButton(
                  label: l10n.trainDone,
                  onPressed: () => context.go(AppRoutes.train),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

/// A record in words: "Unilateral Bench Machine · 98.2 × 8 · most reps at 98.2 kg".
String recordText(AppLocalizations l10n, RecordView r, WorkoutView workout) {
  final name = r.exerciseName ?? workout.name ?? '';
  final set = _setOf(r, workout);
  return switch (r.kind?.value) {
    'HEAVIEST_LOAD' => l10n.trainRecordHeaviest(
      name,
      TrainFormat.load(r.value),
    ),
    'BEST_E1RM' => l10n.trainRecordE1rm(
      name,
      set ?? '',
      TrainFormat.load(r.value),
    ),
    'MOST_REPS_AT_LOAD' => l10n.trainRecordReps(
      name,
      TrainFormat.set(r.atLoad, r.value?.round()),
      TrainFormat.load(r.atLoad),
    ),
    'EXERCISE_VOLUME' => l10n.trainRecordExerciseVolume(
      name,
      TrainFormat.volume(r.value),
    ),
    _ => l10n.trainRecordSessionVolume(
      workout.name ?? '',
      TrainFormat.volume(r.value),
    ),
  };
}

String? _setOf(RecordView r, WorkoutView workout) {
  for (final e in workout.exercises ?? const <ExerciseView>[]) {
    for (final s in e.sets ?? const <SetView>[]) {
      if (s.id != null && s.id == r.setId) {
        return TrainFormat.set(s.loadEntered, s.reps);
      }
    }
  }
  return null;
}

class _TargetBar extends StatelessWidget {
  const _TargetBar({required this.share});

  final double share;

  @override
  Widget build(BuildContext context) {
    final filled = share.clamp(0.0, 1.0);
    final tick = share <= 0 ? 1.0 : (1 / share).clamp(0.0, 1.0);
    return SizedBox(
      height: 18,
      child: LayoutBuilder(
        builder: (context, box) => Stack(
          alignment: Alignment.centerLeft,
          children: [
            Container(
              height: 10,
              decoration: BoxDecoration(
                color: TokenColors.surfaceTrack,
                borderRadius: BorderRadius.circular(5),
              ),
            ),
            Container(
              height: 10,
              width: box.maxWidth * filled,
              decoration: BoxDecoration(
                gradient: TokenGradients.brand,
                borderRadius: BorderRadius.circular(5),
              ),
            ),
            if (share > 1)
              Positioned(
                left: box.maxWidth * tick - 1,
                child: Container(
                  width: 2,
                  height: 18,
                  color: TokenColors.textOnGradient,
                ),
              ),
          ],
        ),
      ),
    );
  }
}

class _Tile extends StatelessWidget {
  const _Tile({required this.label, required this.value});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    return Expanded(
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
        decoration: BoxDecoration(
          color: TokenColors.surfaceGlass,
          borderRadius: BorderRadius.circular(TokenRadius.tile),
          border: Border.all(color: TokenColors.borderGlass),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              label,
              style: TokenText.caption.copyWith(
                fontSize: 12,
                color: TokenColors.textMuted,
              ),
            ),
            FittedBox(
              fit: BoxFit.scaleDown,
              child: Text(
                value,
                style: TokenText.displayM.copyWith(fontSize: 19),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _Card extends StatelessWidget {
  const _Card({required this.label, required this.children});

  final String label;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.fromLTRB(14, 12, 14, 12),
      decoration: BoxDecoration(
        color: TokenColors.surfaceGlass,
        borderRadius: BorderRadius.circular(TokenRadius.card),
        border: Border.all(color: TokenColors.borderGlass),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [SectionLabel(label), ...children],
      ),
    );
  }
}

/// The coach's review of the session (FR-COACH-03), written as the summary
/// opens and streamed in. Opening the summary again shows the same review.
class _SessionReview extends ConsumerStatefulWidget {
  const _SessionReview({required this.workoutId});

  final String workoutId;

  @override
  ConsumerState<_SessionReview> createState() => _SessionReviewState();
}

class _SessionReviewState extends ConsumerState<_SessionReview> {
  late Stream<CoachRun> _run = _start();

  Stream<CoachRun> _start({bool regenerate = false}) => follow(
    ref
        .read(coachStreamsProvider)
        .sessionReview(widget.workoutId, regenerate: regenerate),
  );

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return _Card(
      label: l10n.trainCoachReview,
      children: [
        const SizedBox(height: 8),
        LiveRun(
          key: ObjectKey(_run),
          run: _run,
          onRetry: () => setState(() => _run = _start()),
        ),
      ],
    );
  }
}
