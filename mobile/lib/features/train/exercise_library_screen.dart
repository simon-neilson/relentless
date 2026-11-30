import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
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
import 'library_providers.dart';
import 'train_format.dart';
import 'weight_rules.dart';

/// The exercise library (FR-TRN-01, FR-TRN-02): filter by muscle group or
/// search, see each exercise's equipment, muscles, rule and step, review the
/// ones imported from your log, and add, edit or remove.
class ExerciseLibraryScreen extends ConsumerStatefulWidget {
  const ExerciseLibraryScreen({super.key});

  @override
  ConsumerState<ExerciseLibraryScreen> createState() =>
      _ExerciseLibraryScreenState();
}

class _ExerciseLibraryScreenState extends ConsumerState<ExerciseLibraryScreen> {
  String? _group;
  String _query = '';

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final exercises = ref.watch(exercisesProvider);
    final groups =
        ref.watch(musclesProvider).value ?? const <MuscleGroupItem>[];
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
          AsyncData(:final value) => _list(context, value, groups),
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
  ) {
    final l10n = AppLocalizations.of(context);
    final q = _query.trim().toLowerCase();
    bool inGroup(ExerciseItem e, String group) => (e.muscles ?? const []).any(
      (m) => m.groupKey == group && m.role?.value == 'PRIMARY',
    );
    final shown = all.where((e) {
      if (_group != null && !inGroup(e, _group!)) return false;
      if (q.isEmpty) return true;
      return (e.name ?? '').toLowerCase().contains(q) ||
          (e.aliases ?? const []).any((a) => a.toLowerCase().contains(q));
    }).toList();
    final toReview = all.where((e) => e.reviewed == false).length;
    final byGroup = <String, List<ExerciseItem>>{};
    for (final e in shown) {
      final primary = (e.muscles ?? const [])
          .where((m) => m.role?.value == 'PRIMARY')
          .firstOrNull;
      byGroup.putIfAbsent(primary?.groupKey ?? '', () => []).add(e);
    }
    final order = [for (final g in groups) g.key ?? '', ''];
    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 8, 16, 24).clearSystemBar(context),
      children: [
        TextField(
          decoration: InputDecoration(
            prefixIcon: const Icon(LucideIcons.search),
            hintText: l10n.trainSearchExercises,
          ),
          onChanged: (text) => setState(() => _query = text),
        ),
        const SizedBox(height: 10),
        SizedBox(
          height: TokenLayout.minTouchTarget,
          child: ListView(
            scrollDirection: Axis.horizontal,
            children: [
              _FilterChip(
                label: l10n.trainAllCount(all.length),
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
        if (toReview > 0) ...[
          const SizedBox(height: 10),
          Container(
            padding: const EdgeInsets.all(12),
            decoration: BoxDecoration(
              color: const Color(0x1A2E6BFF),
              borderRadius: BorderRadius.circular(TokenRadius.tile),
              border: Border.all(color: const Color(0x597FB2FF)),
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
          ),
        ],
        for (final key in order)
          if (byGroup[key] case final items?) ...[
            const SizedBox(height: 14),
            SectionLabel(
              key.isEmpty
                  ? l10n.trainNoMuscles
                  : groups.firstWhere((g) => g.key == key).name ?? key,
            ),
            const SizedBox(height: 6),
            for (final e in items) _ExerciseTile(exercise: e),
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
  const _ExerciseTile({required this.exercise});

  final ExerciseItem exercise;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final e = exercise;
    final rule = WeightRule.parse(e.weightRule?.value);
    final tile =
        equipmentKinds
            .where((k) => k.$1 == e.equipment?.value)
            .firstOrNull
            ?.$2 ??
        'OTH';
    final muscles = (e.muscles ?? const []).map((m) => m.name ?? '').join(', ');
    final detail = [
      equipmentLabel(l10n, e.equipment?.value),
      if (muscles.isNotEmpty) muscles,
      rule == WeightRule.asShown
          ? rule.title(l10n).toLowerCase()
          : rule.title(l10n),
      l10n.trainStepKg(TrainFormat.load(e.weightStep)),
    ].join(' · ');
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
            ref.invalidate(exercisesProvider);
          },
          child: Padding(
            padding: const EdgeInsets.all(12),
            child: Row(
              children: [
                Container(
                  width: 44,
                  height: 44,
                  alignment: Alignment.center,
                  decoration: BoxDecoration(
                    color: TokenColors.surfacePill,
                    borderRadius: BorderRadius.circular(TokenRadius.chip),
                  ),
                  child: Text(
                    tile,
                    style: TokenText.label.copyWith(
                      fontSize: 11,
                      color: TokenColors.accentLight,
                    ),
                  ),
                ),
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
                        detail,
                        style: TokenText.caption.copyWith(
                          fontSize: 12,
                          color: TokenColors.textMuted,
                        ),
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
