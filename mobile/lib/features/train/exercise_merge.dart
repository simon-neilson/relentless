import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/gradient_button.dart';
import 'library_providers.dart';
import 'set_edit_sheet.dart';
import 'weight_rules.dart';
import 'weight_units.dart';

final _day = DateFormat('d MMM');

String _date(String? iso) =>
    iso == null ? '' : _day.format(DateTime.parse(iso));

/// Whether two exercises' names or aliases share a word of three letters or
/// more, such as "Incline Press" and "DB Incline Press": a likely match to
/// offer first when merging.
bool sameWords(ExerciseItem a, ExerciseItem b) {
  Set<String> words(ExerciseItem e) => {
    for (final name in [e.name ?? '', ...?e.aliases])
      for (final w in name.toLowerCase().split(
        RegExp(r'[^\p{L}\p{N}]+', unicode: true),
      ))
        if (w.length >= 3) w,
  };
  return words(a).intersection(words(b)).isNotEmpty;
}

/// "14 sessions · 6 Oct to 24 Nov": an exercise's history in a line, or
/// "Not done yet".
String historyLine(AppLocalizations l10n, ExerciseSummary? s) {
  if (s == null || (s.sessions ?? 0) == 0) return l10n.trainNotDoneYet;
  return [
    l10n.trainSessionsN(s.sessions ?? 0),
    l10n.trainFromTo(_date(s.firstDone), _date(s.lastDone)),
  ].join(' · ');
}

/// Merge with another exercise (FR-TRN-02, D61): pick the other one, likely
/// matches first, then compare the two and choose which to keep. Returns the
/// id of the exercise kept, or null if nothing was merged.
Future<String?> startMerge(
  BuildContext context,
  WidgetRef ref,
  ExerciseItem from,
) async {
  final l10n = AppLocalizations.of(context);
  final all = await ref.read(exercisesProvider.future);
  final summaries = await ref.read(exerciseSummariesProvider.future);
  final groups = await ref.read(exerciseDuplicatesProvider.future);
  if (!context.mounted) return null;
  final others = [
    for (final e in all)
      if (e.id != from.id) e,
  ];
  final grouped = {
    for (final g in groups)
      if (g.any((e) => e.id == from.id))
        for (final e in g) e.id,
  };
  final likely = others
      .where((e) => grouped.contains(e.id) || sameWords(e, from))
      .toList();
  final picked = await pickExercise(
    context,
    title: l10n.trainMergeSameAs(from.name ?? ''),
    hint: l10n.trainMergePickHint,
    exercises: others,
    first: likely,
    firstLabel: l10n.trainLikelyMatches,
    subtitle: (e) => Text(historyLine(l10n, summaries[e.id])),
  );
  if (picked == null || !context.mounted) return null;
  return compareAndMerge(context, ref, [from, picked]);
}

/// "Keep which one?" for [group], side by side, then the merge with Undo.
/// Returns the id of the exercise kept, or null if nothing was merged.
Future<String?> compareAndMerge(
  BuildContext context,
  WidgetRef ref,
  List<ExerciseItem> group,
) async {
  final l10n = AppLocalizations.of(context);
  final messenger = ScaffoldMessenger.of(context);
  final summaries = await ref.read(exerciseSummariesProvider.future);
  if (!context.mounted) return null;
  final keep = await showAppSheet<ExerciseItem>(
    context: context,
    isScrollControlled: true,
    backgroundColor: TokenColors.bgBase,
    builder: (_) => _KeepWhich(group: group, summaries: summaries),
  );
  if (keep == null || !context.mounted) return null;
  final api = ref.read(apiProvider).training;
  // The page that started the merge may be gone by the time Undo is tapped.
  final container = ProviderScope.containerOf(context, listen: false);
  final merges = <String>[];
  try {
    for (final other in group.where((e) => e.id != keep.id)) {
      final result = await api.postExercisesByIdMerge(
        id: other.id!,
        body: MergeExerciseRequest(intoId: keep.id!),
      );
      if (result.mergeId case final id?) merges.add(id);
    }
  } on Object catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
  }
  _refresh(ref);
  if (merges.isEmpty) return null;
  messenger.showSnackBar(
    SnackBar(
      content: Text(l10n.trainMergedInto(keep.name ?? '')),
      action: SnackBarAction(
        label: l10n.logUndo,
        onPressed: () async {
          try {
            for (final id in merges.reversed) {
              await api.postExercisesMergesByMergeIdUndo(mergeId: id);
            }
            messenger.showSnackBar(
              SnackBar(content: Text(l10n.trainMergeUndone)),
            );
          } on Object catch (error) {
            messenger.showSnackBar(
              SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
            );
          }
          container
            ..invalidate(exercisesProvider)
            ..invalidate(exerciseSummariesProvider)
            ..invalidate(exerciseDuplicatesProvider);
        },
      ),
    ),
  );
  return keep.id;
}

/// Says a group of likely duplicates are not the same (FR-TRN-02).
Future<void> notTheSame(
  BuildContext context,
  WidgetRef ref,
  List<ExerciseItem> group,
) async {
  final l10n = AppLocalizations.of(context);
  final messenger = ScaffoldMessenger.of(context);
  try {
    await ref
        .read(apiProvider)
        .training
        .postExercisesDuplicatesDismiss(
          body: DismissDuplicatesRequest(
            exerciseIds: [for (final e in group) e.id!],
          ),
        );
  } on Object catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
  }
  ref.invalidate(exerciseDuplicatesProvider);
}

void _refresh(WidgetRef ref) {
  ref
    ..invalidate(exercisesProvider)
    ..invalidate(exerciseSummariesProvider)
    ..invalidate(exerciseDuplicatesProvider);
}

class _KeepWhich extends StatefulWidget {
  const _KeepWhich({required this.group, required this.summaries});

  final List<ExerciseItem> group;
  final Map<String, ExerciseSummary> summaries;

  @override
  State<_KeepWhich> createState() => _KeepWhichState();
}

class _KeepWhichState extends State<_KeepWhich> {
  // The one with the most history is chosen to keep.
  late ExerciseItem _keep =
      ([...widget.group]..sort(
            (a, b) => (widget.summaries[b.id]?.sets ?? 0).compareTo(
              widget.summaries[a.id]?.sets ?? 0,
            ),
          ))
          .first;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final others = widget.group.where((e) => e.id != _keep.id).toList();
    final sessions = widget.group.fold<int>(
      0,
      (n, e) => n + (widget.summaries[e.id]?.sessions ?? 0),
    );
    final sets = widget.group.fold<int>(
      0,
      (n, e) => n + (widget.summaries[e.id]?.sets ?? 0),
    );
    final rules = {
      for (final e in widget.group)
        WeightRule.parse(e.weightRule?.value).title(l10n),
    };
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return Padding(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s16,
        TokenLayout.screenPaddingX,
        0,
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(l10n.trainKeepWhich, style: TokenText.title),
          const SizedBox(height: TokenSpace.s4),
          Text(l10n.trainKeepWhichBody, style: muted),
          const SizedBox(height: TokenSpace.s14),
          for (final e in widget.group) ...[
            _KeepCard(
              exercise: e,
              summary: widget.summaries[e.id],
              selected: e.id == _keep.id,
              onTap: () => setState(() => _keep = e),
            ),
            const SizedBox(height: TokenSpace.s10),
          ],
          Container(
            padding: const EdgeInsets.all(TokenSpace.s12),
            decoration: BoxDecoration(
              color: TokenColors.accentLight.withValues(alpha: 0.08),
              borderRadius: BorderRadius.circular(TokenRadius.tile),
            ),
            child: Text(
              l10n.trainMergeAfter(
                _keep.name ?? '',
                l10n.trainSessionsN(sessions),
                l10n.trainSetsN(sets),
                others.map((e) => e.name ?? '').join(', '),
              ),
              style: TokenText.bodyS.copyWith(fontSize: 13),
            ),
          ),
          if (rules.length > 1) ...[
            const SizedBox(height: TokenSpace.s10),
            Text(
              l10n.trainMergeRulesDiffer(rules.join(', ')),
              style: TokenText.bodyS.copyWith(
                fontSize: 13,
                color: TokenColors.statusWarning,
              ),
            ),
          ],
          BottomActionBar(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                GradientButton(
                  label: l10n.trainMergeIntoButton(_keep.name ?? ''),
                  onPressed: () => Navigator.of(context).pop(_keep),
                ),
                const SizedBox(height: TokenSpace.s8),
                Text(l10n.trainYouCanUndo, style: muted),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _KeepCard extends StatelessWidget {
  const _KeepCard({
    required this.exercise,
    required this.summary,
    required this.selected,
    required this.onTap,
  });

  final ExerciseItem exercise;
  final ExerciseSummary? summary;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final s = summary;
    final lines = [
      if (s != null && (s.sessions ?? 0) > 0) ...[
        '${l10n.trainSessionsN(s.sessions ?? 0)} · ${l10n.trainSetsN(s.sets ?? 0)}',
        [
          l10n.trainFromTo(_date(s.firstDone), _date(s.lastDone)),
          if (s.heaviestLoad case final kg?)
            l10n.trainHeaviestKg(
              WeightFormat.load(kg, unitOfItem(exercise)),
              unitOfItem(exercise).symbol(l10n),
            ),
        ].join(' · '),
      ] else
        l10n.trainNotDoneYet,
    ];
    return Semantics(
      selected: selected,
      button: true,
      child: Material(
        color: TokenColors.surfaceGlass,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(TokenRadius.tile),
          side: BorderSide(
            color: selected ? TokenColors.accentLight : TokenColors.borderGlass,
          ),
        ),
        child: InkWell(
          borderRadius: BorderRadius.circular(TokenRadius.tile),
          onTap: onTap,
          child: Padding(
            padding: const EdgeInsets.all(TokenSpace.s14),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Icon(
                  selected
                      ? Icons.radio_button_checked
                      : Icons.radio_button_unchecked,
                  size: 20,
                  color: selected
                      ? TokenColors.accentLight
                      : TokenColors.textMuted,
                ),
                const SizedBox(width: TokenSpace.s12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        exercise.name ?? '',
                        style: TokenText.bodyS.copyWith(
                          fontWeight: FontWeight.w600,
                          fontSize: 15,
                        ),
                      ),
                      const SizedBox(height: TokenSpace.s4),
                      for (final line in lines)
                        Text(
                          line,
                          style: TokenText.caption.copyWith(
                            fontSize: 12,
                            color: TokenColors.textMuted,
                          ),
                        ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
