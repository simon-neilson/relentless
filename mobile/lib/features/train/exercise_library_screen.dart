import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../../ui/segmented.dart';
import 'exercise_merge.dart';
import 'library_providers.dart';
import 'train_format.dart';
import 'weight_rules.dart';

/// The exercise library (FR-TRN-01, FR-TRN-02, FR-TRN-47): every exercise
/// with its history at a glance, most recent first (or by muscle, or A–Z).
/// Tapping one opens its page; likely duplicates can be compared and merged.
final _day = DateFormat('d MMM');

class ExerciseLibraryScreen extends ConsumerStatefulWidget {
  const ExerciseLibraryScreen({super.key});

  @override
  ConsumerState<ExerciseLibraryScreen> createState() =>
      _ExerciseLibraryScreenState();
}

enum _Order { recent, byMuscle, az }

class _ExerciseLibraryScreenState extends ConsumerState<ExerciseLibraryScreen> {
  String? _group;
  String _query = '';
  _Order _order = _Order.recent;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final exercises = ref.watch(exercisesProvider);
    final groups =
        ref.watch(musclesProvider).value ?? const <MuscleGroupItem>[];
    final summaries =
        ref.watch(exerciseSummariesProvider).value ??
        const <String, ExerciseSummary>{};
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.trainExercises),
          actions: [
            IconButton(
              icon: const Icon(LucideIcons.plus),
              tooltip: l10n.trainAddExercise,
              onPressed: () async {
                await context.push(AppRoutes.trainExerciseNew);
                ref.invalidate(exercisesProvider);
              },
            ),
          ],
        ),
        body: switch (exercises) {
          AsyncData(:final value) => _list(context, value, groups, summaries),
          AsyncError(:final error) => Padding(
            padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
            child: Column(
              children: [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                TextButton(
                  onPressed: () => ref.invalidate(exercisesProvider),
                  child: Text(l10n.tryAgain),
                ),
              ],
            ),
          ),
          _ => const Center(child: CircularProgressIndicator()),
        },
      ),
    );
  }

  Widget _list(
    BuildContext context,
    List<ExerciseItem> all,
    List<MuscleGroupItem> groups,
    Map<String, ExerciseSummary> summaries,
  ) {
    final l10n = AppLocalizations.of(context);
    final shown = _shown(all);
    final sections = _sections(l10n, shown, groups, summaries);
    final toReview = all.where((e) => e.reviewed == false).length;
    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 8, 16, 24).clearSystemBar(context),
      children: [
        ..._controls(l10n, all.length, groups),
        if (toReview > 0) ...[
          const SizedBox(height: 10),
          _reviewBanner(l10n, toReview),
        ],
        for (final group
            in ref.watch(exerciseDuplicatesProvider).value ??
                const <List<ExerciseItem>>[])
          if (group.length > 1) ...[
            const SizedBox(height: 10),
            _DuplicatesCard(group: group),
          ],
        for (final (label, items) in sections) ...[
          const SizedBox(height: 14),
          if (label.isNotEmpty) ...[
            SectionLabel(label),
            const SizedBox(height: 6),
          ],
          for (final e in items)
            _ExerciseTile(exercise: e, summary: summaries[e.id]),
        ],
        if (shown.isEmpty) ...[
          const SizedBox(height: 24),
          Text(
            l10n.trainNoExercises,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ],
    );
  }

  /// The exercises in the chosen muscle group that match the search.
  List<ExerciseItem> _shown(List<ExerciseItem> all) {
    final q = _query.trim().toLowerCase();
    bool inGroup(ExerciseItem e, String group) => (e.muscles ?? const []).any(
      (m) => m.groupKey == group && m.role?.value == 'PRIMARY',
    );
    return all.where((e) {
      if (_group != null && !inGroup(e, _group!)) return false;
      if (q.isEmpty) return true;
      return (e.name ?? '').toLowerCase().contains(q) ||
          (e.aliases ?? const []).any((a) => a.toLowerCase().contains(q));
    }).toList();
  }

  static int _byName(ExerciseItem a, ExerciseItem b) =>
      (a.name ?? '').toLowerCase().compareTo((b.name ?? '').toLowerCase());

  /// Each section: its label and its exercises, in the order chosen.
  List<(String, List<ExerciseItem>)> _sections(
    AppLocalizations l10n,
    List<ExerciseItem> shown,
    List<MuscleGroupItem> groups,
    Map<String, ExerciseSummary> summaries,
  ) => switch (_order) {
    _Order.recent => _byRecent(l10n, shown, summaries),
    _Order.byMuscle => _byMuscle(l10n, shown, groups),
    _Order.az => [if (shown.isNotEmpty) ('', shown..sort(_byName))],
  };

  static List<(String, List<ExerciseItem>)> _byRecent(
    AppLocalizations l10n,
    List<ExerciseItem> shown,
    Map<String, ExerciseSummary> summaries,
  ) {
    String? lastDone(ExerciseItem e) => summaries[e.id]?.lastDone;
    final done = shown.where((e) => lastDone(e) != null).toList()
      ..sort((a, b) => lastDone(b)!.compareTo(lastDone(a)!));
    final notYet = shown.where((e) => lastDone(e) == null).toList()
      ..sort(_byName);
    return [
      if (done.isNotEmpty) (l10n.trainDoneLately, done),
      if (notYet.isNotEmpty) (l10n.trainNotDoneYet, notYet),
    ];
  }

  static List<(String, List<ExerciseItem>)> _byMuscle(
    AppLocalizations l10n,
    List<ExerciseItem> shown,
    List<MuscleGroupItem> groups,
  ) {
    final byGroup = <String, List<ExerciseItem>>{};
    for (final e in shown) {
      final primary = (e.muscles ?? const [])
          .where((m) => m.role?.value == 'PRIMARY')
          .firstOrNull;
      byGroup.putIfAbsent(primary?.groupKey ?? '', () => []).add(e);
    }
    return [
      for (final key in [for (final g in groups) g.key ?? '', ''])
        if (byGroup[key] case final items?)
          (
            key.isEmpty
                ? l10n.trainNoMuscles
                : groups.firstWhere((g) => g.key == key).name ?? key,
            items,
          ),
    ];
  }

  /// The search, the order and the muscle group filter.
  List<Widget> _controls(
    AppLocalizations l10n,
    int count,
    List<MuscleGroupItem> groups,
  ) => [
    TextField(
      decoration: InputDecoration(
        prefixIcon: const Icon(LucideIcons.search),
        hintText: l10n.trainSearchExercises,
      ),
      onChanged: (text) => setState(() => _query = text),
    ),
    const SizedBox(height: 10),
    Segmented<_Order>(
      semanticLabel: l10n.trainSortLabel,
      segments: [
        (_Order.recent, l10n.trainSortRecent),
        (_Order.byMuscle, l10n.trainSortByMuscle),
        (_Order.az, l10n.trainSortAz),
      ],
      selected: _order,
      onSelected: (order) => setState(() => _order = order),
    ),
    const SizedBox(height: 10),
    SizedBox(
      height: TokenLayout.minTouchTarget,
      child: ListView(
        scrollDirection: Axis.horizontal,
        children: [
          _FilterChip(
            label: l10n.trainAllCount(count),
            selected: _group == null,
            onTap: () => setState(() => _group = null),
          ),
          for (final g in groups)
            _FilterChip(
              label: g.name ?? '',
              selected: _group == g.key,
              onTap: () => setState(() => _group = g.key),
            ),
        ],
      ),
    ),
  ];

  Widget _reviewBanner(AppLocalizations l10n, int toReview) => Container(
    padding: const EdgeInsets.all(12),
    decoration: BoxDecoration(
      color: TokenColors.selectedFill,
      borderRadius: BorderRadius.circular(TokenRadius.tile),
      border: Border.all(color: TokenColors.selectedLine),
    ),
    child: Row(
      children: [
        Expanded(
          child: Text(
            l10n.trainToReview(toReview),
            style: TokenText.bodyS.copyWith(fontSize: 13),
          ),
        ),
        TextButton(
          onPressed: () => setState(() => _query = ''),
          child: Text(l10n.trainReview),
        ),
      ],
    ),
  );
}

class _FilterChip extends StatelessWidget {
  const _FilterChip({
    required this.label,
    required this.selected,
    required this.onTap,
  });

  final String label;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(right: 6),
      child: ChoiceChip(
        label: Text(label),
        selected: selected,
        onSelected: (_) => onTap(),
      ),
    );
  }
}

class _ExerciseTile extends ConsumerWidget {
  const _ExerciseTile({required this.exercise, this.summary});

  final ExerciseItem exercise;

  /// Its history at a glance: last done, its best set that day, sessions.
  final ExerciseSummary? summary;

  /// Equipment, muscles and how the weight counts.
  String _detail(AppLocalizations l10n) {
    final e = exercise;
    final rule = WeightRule.parse(e.weightRule?.value);
    final muscles = (e.muscles ?? const []).map((m) => m.name ?? '').join(', ');
    return [
      equipmentLabel(l10n, e.equipment?.value),
      if (muscles.isNotEmpty) muscles,
      if (rule != WeightRule.asShown) rule.title(l10n),
    ].join(' · ');
  }

  /// Last done, its best set that day and the sessions, or not done yet.
  String _history(AppLocalizations l10n) {
    final s = summary;
    if (s?.lastDone == null) return l10n.trainNotDoneYet;
    return [
      _day.format(DateTime.parse(s!.lastDone!)),
      if (s.lastBest case final best?)
        l10n.trainBestShort(
          TrainFormat.set(best.loadEntered ?? best.loadCounted, best.reps),
        ),
      l10n.trainSessionsN(s.sessions ?? 0),
    ].join(' · ');
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final e = exercise;
    final tile =
        equipmentKinds
            .where((k) => k.$1 == e.equipment?.value)
            .firstOrNull
            ?.$2 ??
        'OTH';
    final caption = TokenText.caption.copyWith(fontSize: 12);
    return Padding(
      padding: const EdgeInsets.only(bottom: 8),
      child: Material(
        color: TokenColors.surfaceGlass,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(TokenRadius.tile),
          side: const BorderSide(color: TokenColors.borderGlass),
        ),
        child: InkWell(
          borderRadius: BorderRadius.circular(TokenRadius.tile),
          onTap: () async {
            await context.push(AppRoutes.trainExercise(e.id!));
            ref
              ..invalidate(exercisesProvider)
              ..invalidate(exerciseSummariesProvider);
          },
          child: Padding(
            padding: const EdgeInsets.all(12),
            child: Row(
              children: [
                _EquipmentBadge(tile),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        e.name ?? '',
                        style: TokenText.bodyS.copyWith(
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      Text(
                        _history(l10n),
                        style: caption.copyWith(
                          color: summary?.lastDone == null
                              ? TokenColors.textMuted
                              : TokenColors.textPrimary,
                        ),
                      ),
                      Text(
                        _detail(l10n),
                        style: caption.copyWith(color: TokenColors.textMuted),
                      ),
                    ],
                  ),
                ),
                if (e.reviewed == false)
                  Padding(
                    padding: const EdgeInsets.only(left: 8),
                    child: Text(
                      l10n.trainCheck,
                      style: TokenText.caption.copyWith(
                        color: TokenColors.statusWarning,
                      ),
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

/// The equipment's short code in a pill, at the start of an exercise row.
class _EquipmentBadge extends StatelessWidget {
  const _EquipmentBadge(this.code);

  final String code;

  @override
  Widget build(BuildContext context) => Container(
    width: 44,
    height: 44,
    alignment: Alignment.center,
    decoration: BoxDecoration(
      color: TokenColors.surfacePill,
      borderRadius: BorderRadius.circular(TokenRadius.chip),
    ),
    child: Text(
      code,
      style: TokenText.label.copyWith(
        fontSize: 11,
        color: TokenColors.accentLight,
      ),
    ),
  );
}

String equipmentLabel(AppLocalizations l10n, String? equipment) =>
    switch (equipment) {
      'MACHINE' => l10n.trainEquipmentMachine,
      'CABLE' => l10n.trainEquipmentCable,
      'BARBELL' => l10n.trainEquipmentBarbell,
      'DUMBBELL' => l10n.trainEquipmentDumbbell,
      'SMITH' => l10n.trainEquipmentSmith,
      'BODYWEIGHT' => l10n.trainEquipmentBodyweight,
      _ => l10n.trainEquipmentOther,
    };

/// A group of exercises that look like the same one (FR-TRN-02, D61):
/// compare them and pick the one to keep, or say they're not the same so it
/// stops asking.
class _DuplicatesCard extends ConsumerWidget {
  const _DuplicatesCard({required this.group});

  final List<ExerciseItem> group;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return Container(
      padding: const EdgeInsets.fromLTRB(12, 12, 12, 4),
      decoration: BoxDecoration(
        color: TokenColors.accentBlue.withValues(alpha: 0.1),
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        border: Border.all(
          color: TokenColors.accentLight.withValues(alpha: 0.35),
        ),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            l10n.trainDuplicatesTitle,
            style: TokenText.bodyS.copyWith(fontSize: 13),
          ),
          const SizedBox(height: 2),
          Text(
            group.map((e) => e.name ?? '').join(' · '),
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
          Row(
            mainAxisAlignment: MainAxisAlignment.end,
            children: [
              TextButton(
                onPressed: () => notTheSame(context, ref, group),
                child: Text(l10n.trainNotTheSame),
              ),
              TextButton(
                onPressed: () => compareAndMerge(context, ref, group),
                child: Text(l10n.trainCompareAndMerge),
              ),
            ],
          ),
        ],
      ),
    );
  }
}
