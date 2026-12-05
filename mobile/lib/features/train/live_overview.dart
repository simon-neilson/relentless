import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/gradient_text.dart';
import 'exercise_picker.dart';
import 'library_providers.dart';
import 'live_exercise_card.dart';
import 'live_session.dart';
import 'live_timed.dart';
import 'session_kinds_providers.dart';
import 'set_feedback.dart';
import 'set_quantities.dart';
import 'train_format.dart';
import 'weight_units.dart';

/// The live session under the header (FR-TRN-08, FR-TRN-11): the volume to
/// beat and pace, the exercise chips, the current exercise with every set
/// beside last week's, and the exercise up next.
///
/// A session whose type records no weight, such as study or practice, shows
/// its running time, its notes and any exercises of its own instead, with
/// nothing about kg, volume or a first exercise to pick (FR-TRN-40).
class LiveOverview extends ConsumerWidget {
  const LiveOverview({
    super.key,
    required this.state,
    required this.celebrate,
    required this.onTimerFinish,
    this.onTick,
  });

  final LiveSessionState state;
  final bool celebrate;

  /// Logs the open set, when its timer is finished from the notification.
  final VoidCallback onTimerFinish;

  /// Logs a set from its row's tick (FR-TRN-08).
  final void Function(int setNo)? onTick;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final workout = state.workout!;
    final exercises = workout.exercises ?? const [];
    final index = state.exerciseIndex.clamp(
      0,
      exercises.isEmpty ? 0 : exercises.length - 1,
    );
    final next = index + 1 < exercises.length ? exercises[index + 1] : null;
    final categories = ref.watch(sessionCategoriesProvider);
    final weights = showsWeights(workout, categories);
    if (weights == null) {
      return const Center(child: CircularProgressIndicator());
    }
    if (!weights) {
      final typeId = workout.sessionTypeId;
      final kind = kindOf(categories.value ?? const [], typeId);
      // Exercises of this type in your library, to add any as you go.
      final library = (ref.watch(exercisesProvider).value ?? const []).any(
        (e) => typeId != null && e.sessionTypeId == typeId,
      );
      return ListView(
        padding: const EdgeInsets.fromLTRB(
          12,
          10,
          12,
          120,
        ).clearSystemBar(context),
        children: [
          TimedClockCard(workout: workout, kind: kind),
          if (exercises.isNotEmpty) ...[
            const SizedBox(height: 10),
            _ExerciseChips(
              exercises: exercises,
              selected: index,
              sessionTypeId: typeId,
              canAdd: library,
            ),
            const SizedBox(height: 10),
            LiveExerciseCard(
              state: state,
              exercise: exercises[index],
              onTimerFinish: onTimerFinish,
              onTick: onTick,
            ),
            if (next != null) ...[
              const SizedBox(height: 10),
              _UpNext(exercise: next),
            ],
          ],
          const SizedBox(height: 10),
          SessionNotesCard(
            key: ValueKey(('notes', workout.id)),
            notes: workout.notes ?? '',
            onChanged: ref.read(liveSessionProvider.notifier).setNotes,
          ),
          if (exercises.isEmpty && library) ...[
            const SizedBox(height: 4),
            Center(
              child: TextButton.icon(
                key: const ValueKey('trainAddFromLibrary'),
                icon: const Icon(LucideIcons.plus, size: 16),
                label: Text(AppLocalizations.of(context).trainAddOwnExercise),
                onPressed: () =>
                    addExerciseToSession(context, ref, sessionTypeId: typeId),
              ),
            ),
          ],
        ],
      );
    }
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        12,
        10,
        12,
        120,
      ).clearSystemBar(context),
      children: [
        _VolumeCard(
          workout: workout,
          celebrate: celebrate,
          unit: ref.watch(gymWeightUnitProvider),
        ),
        const SizedBox(height: 10),
        _ExerciseChips(exercises: exercises, selected: index),
        const SizedBox(height: 10),
        if (exercises.isNotEmpty)
          LiveExerciseCard(
            state: state,
            exercise: exercises[index],
            onTimerFinish: onTimerFinish,
            onTick: onTick,
          )
        else
          const _FirstExercise(),
        if (next != null) ...[
          const SizedBox(height: 10),
          _UpNext(exercise: next),
        ],
      ],
    );
  }
}

/// Live volume against the previous same session, and the pace (FR-TRN-11).
class _VolumeCard extends StatelessWidget {
  const _VolumeCard({
    required this.workout,
    required this.celebrate,
    required this.unit,
  });

  final WorkoutView workout;
  final bool celebrate;

  /// The gym-weights default: the session's volume shows in it (FR-TRN-49).
  final WeightUnit unit;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final volume = workout.volume ?? 0;
    final previous = workout.previousVolume;
    final pace = workout.pace;
    final share = previous == null || previous == 0
        ? 0.0
        : (volume / previous).clamp(0, 1).toDouble();
    final lastShare = previous == null || previous == 0 || pace?.last == null
        ? 0.0
        : (pace!.last! / previous).clamp(0, 1).toDouble();
    return AnimatedContainer(
      duration: TokenMotion.slow,
      curve: TokenMotion.ease,
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
      decoration: BoxDecoration(
        color: TokenColors.surfaceGlass,
        borderRadius: BorderRadius.circular(20),
        border: Border.all(color: TokenColors.borderGlass),
        boxShadow: [
          celebrate
              ? const BoxShadow(
                  color: TokenColors.selectedGlow,
                  blurRadius: 48,
                  spreadRadius: 4,
                )
              : TokenGlow.card,
        ],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              GradientText(
                WeightFormat.volume(volume, unit),
                style: TokenText.displayL.copyWith(
                  fontSize: 26,
                  fontWeight: FontWeight.w700,
                ),
              ),
              const SizedBox(width: 6),
              Expanded(
                child: Text(
                  previous == null
                      ? unit.symbol(l10n)
                      : l10n.trainOfLast(
                          WeightFormat.volume(previous, unit),
                          workout.name ?? '',
                          unit.symbol(l10n),
                        ),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              ),
              Text(
                l10n.trainSetsOf(
                  workout.setsDone ?? 0,
                  workout.setsPlanned ?? 0,
                ),
                style: TokenText.caption.copyWith(
                  fontSize: 12,
                  color: TokenColors.textMuted,
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          _VolumeBar(share: share, lastShare: lastShare),
          if (pace?.percent != null) ...[
            const SizedBox(height: 8),
            Row(
              children: [
                _Badge(TrainFormat.percent(pace!.percent)),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    (pace.percent ?? 0) >= 0
                        ? l10n.trainAheadOfLast(
                            workout.name ?? '',
                            WeightFormat.volume(pace.last, unit),
                            unit.symbol(l10n),
                          )
                        : l10n.trainBehindLast(
                            workout.name ?? '',
                            WeightFormat.volume(pace.last, unit),
                            unit.symbol(l10n),
                          ),
                    style: TokenText.caption.copyWith(
                      fontSize: 12,
                      color: TokenColors.textMuted,
                    ),
                  ),
                ),
              ],
            ),
          ],
          if (workout.beatPrevious == true) ...[
            const SizedBox(height: 6),
            GradientText(
              l10n.trainBeatLastVolume,
              style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
            ),
          ],
        ],
      ),
    );
  }
}

/// Today's volume as a share of last time's, over how far last time had got
/// by the same sets.
class _VolumeBar extends StatelessWidget {
  const _VolumeBar({required this.share, required this.lastShare});

  final double share;
  final double lastShare;

  @override
  Widget build(BuildContext context) => Semantics(
    label: AppLocalizations.of(context)
        .trainProgressSemantics((share * 100).round()),
    child: SizedBox(
      height: 8,
      child: Stack(
        children: [
          Container(
            decoration: BoxDecoration(
              color: TokenColors.surfaceTrack,
              borderRadius: BorderRadius.circular(4),
            ),
          ),
          FractionallySizedBox(
            widthFactor: lastShare,
            child: Container(
              decoration: BoxDecoration(
                color: TokenColors.textFaint,
                borderRadius: BorderRadius.circular(4),
              ),
            ),
          ),
          AnimatedFractionallySizedBox(
            duration: TokenMotion.slow,
            curve: TokenMotion.ease,
            widthFactor: share,
            child: Container(
              decoration: BoxDecoration(
                gradient: TokenGradients.brand,
                borderRadius: BorderRadius.circular(4),
              ),
            ),
          ),
        ],
      ),
    ),
  );
}

class _Badge extends StatelessWidget {
  const _Badge(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
      decoration: BoxDecoration(
        color: TokenColors.accentLight,
        borderRadius: BorderRadius.circular(10),
      ),
      child: Text(
        text,
        style: TokenText.caption.copyWith(
          fontSize: 12,
          fontWeight: FontWeight.w700,
          color: TokenColors.textOnGradient,
        ),
      ),
    );
  }
}

/// One chip per exercise, "Bench 2/4", to jump between them (FR-TRN-08).
class _ExerciseChips extends ConsumerWidget {
  const _ExerciseChips({
    required this.exercises,
    required this.selected,
    this.sessionTypeId,
    this.canAdd = true,
  });

  final List<ExerciseView> exercises;
  final int selected;

  /// For a session that records no weight: the add chip offers only your
  /// exercises of its type, and shows only when there are some.
  final String? sessionTypeId;
  final bool canAdd;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return SizedBox(
      height: TokenLayout.minTouchTarget,
      child: ListView.separated(
        scrollDirection: Axis.horizontal,
        // The last chip adds an exercise to this session (FR-TRN-28).
        itemCount: exercises.length + (canAdd ? 1 : 0),
        separatorBuilder: (_, _) => const SizedBox(width: 6),
        itemBuilder: (context, i) {
          if (i == exercises.length) {
            return _AddExerciseChip(sessionTypeId: sessionTypeId);
          }
          final e = exercises[i];
          final active = i == selected;
          // A finished exercise shows how it went against last time.
          final change = SetFeedback.exercisePercent(e);
          return Semantics(
            selected: active,
            button: true,
            label: change == null
                ? l10n.trainChipSemantics(
                    e.name ?? '',
                    e.setsDone ?? 0,
                    e.plannedSets ?? 0,
                  )
                : l10n.trainChipDoneSemantics(
                    e.name ?? '',
                    e.setsDone ?? 0,
                    TrainFormat.percent(change),
                  ),
            excludeSemantics: true,
            child: InkWell(
              borderRadius: BorderRadius.circular(22),
              onTap: () =>
                  ref.read(liveSessionProvider.notifier).selectExercise(i),
              child: Container(
                constraints: const BoxConstraints(maxWidth: 170),
                padding: const EdgeInsets.symmetric(horizontal: 12),
                decoration: BoxDecoration(
                  borderRadius: BorderRadius.circular(22),
                  color: active
                      ? TokenColors.selectedFillStrong
                      : TokenColors.surfaceInset,
                  border: Border.all(
                    color: active
                        ? TokenColors.selectedBorderStrong
                        : TokenColors.borderGlass,
                  ),
                ),
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Flexible(
                      child: Text(
                        e.name ?? '',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TokenText.caption.copyWith(
                          fontSize: 12,
                          fontWeight: active
                              ? FontWeight.w600
                              : FontWeight.w400,
                          color: TokenColors.textPrimary,
                        ),
                      ),
                    ),
                    const SizedBox(width: 6),
                    Text(
                      '${e.setsDone ?? 0}/${e.plannedSets ?? 0}',
                      style: TokenText.caption.copyWith(
                        fontSize: 12,
                        color: active
                            ? TokenColors.accentLight
                            : TokenColors.textMuted,
                      ),
                    ),
                    if (change != null) ...[
                      const SizedBox(width: 6),
                      Text(
                        TrainFormat.percent(change),
                        style: TokenText.caption.copyWith(
                          fontSize: 12,
                          fontWeight: FontWeight.w700,
                          color: change >= 0
                              ? TokenColors.accentLight
                              : TokenColors.statusWarning,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
            ),
          );
        },
      ),
    );
  }
}

/// Picks an exercise from the library and adds it to this session only
/// (FR-TRN-28): any, or only those of [sessionTypeId].
Future<void> addExerciseToSession(
  BuildContext context,
  WidgetRef ref, {
  String? sessionTypeId,
}) async {
  final picked = await showAppSheet<ExerciseItem>(
    context: context,
    isScrollControlled: true,
    backgroundColor: TokenColors.bgBase,
    builder: (_) => ExercisePicker(sessionTypeId: sessionTypeId),
  );
  if (picked == null) return;
  ref.read(liveSessionProvider.notifier).addExercise(picked);
}

class _AddExerciseChip extends ConsumerWidget {
  const _AddExerciseChip({this.sessionTypeId});

  final String? sessionTypeId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      button: true,
      label: l10n.trainAddToSession,
      excludeSemantics: true,
      child: InkWell(
        key: const ValueKey('trainAddToSession'),
        borderRadius: BorderRadius.circular(22),
        onTap: () =>
            addExerciseToSession(context, ref, sessionTypeId: sessionTypeId),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 12),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(22),
            border: Border.all(color: TokenColors.borderGlass),
          ),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              const Icon(
                LucideIcons.plus,
                size: 14,
                color: TokenColors.accentLight,
              ),
              const SizedBox(width: 4),
              Text(
                l10n.trainAddToSessionShort,
                style: TokenText.caption.copyWith(
                  fontSize: 12,
                  color: TokenColors.accentLight,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// A session with nothing in it yet, such as a quick workout (FR-TRN-28).
class _FirstExercise extends ConsumerWidget {
  const _FirstExercise();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(l10n.trainFirstExerciseTitle, style: TokenText.displayM),
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.trainFirstExerciseBody,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s16),
          GradientButton(
            label: l10n.trainAddToSession,
            onPressed: () => addExerciseToSession(context, ref),
          ),
        ],
      ),
    );
  }
}

/// The next exercise with last week's sets (FR-TRN-08).
class _UpNext extends StatelessWidget {
  const _UpNext({required this.exercise});

  final ExerciseView exercise;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final last = exercise.lastTime ?? const [];
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      decoration: BoxDecoration(
        color: TokenColors.surfaceFaint,
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        border: Border.all(color: TokenColors.borderFaint),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  l10n.trainUpNext(exercise.name ?? ''),
                  style: TokenText.bodyS.copyWith(
                    fontSize: 13,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ),
              if (exercise.previousVolume != null)
                Text(
                  l10n.trainLastVolume(
                    WeightFormat.volume(
                      exercise.previousVolume,
                      unitOf(exercise),
                    ),
                    unitOf(exercise).symbol(l10n),
                  ),
                  style: TokenText.caption.copyWith(
                    fontSize: 12,
                    color: TokenColors.textMuted,
                  ),
                ),
            ],
          ),
          const SizedBox(height: 4),
          Text(
            last.isEmpty
                ? l10n.trainNoHistory
                : l10n.trainLastWeekSets(
                    last
                        .map((s) => figuresOf(l10n, exercise, s.toJson()))
                        .join(' · '),
                  ),
            style: TokenText.caption.copyWith(
              fontSize: 12,
              color: TokenColors.textMuted,
            ),
          ),
        ],
      ),
    );
  }
}

/// Whether the live session shows the mic for logging a set by voice
/// (FR-TRN-10). Off until voice logging of sets works.
const voiceSets = false;
