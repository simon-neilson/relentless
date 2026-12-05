import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/section_label.dart';
import 'exercise_library_screen.dart';
import 'library_providers.dart';

/// One row in the picker: an exercise in your library, or a starter one that
/// joins your library when you pick it (FR-TRN-02).
class _Choice {
  _Choice.own(ExerciseItem e)
    : own = e,
      starter = null,
      name = e.name ?? '',
      aliases = e.aliases ?? const [],
      equipment = e.equipment?.value,
      muscles = e.muscles ?? const [];

  _Choice.starter(CatalogExerciseItem e)
    : own = null,
      starter = e,
      name = e.name ?? '',
      aliases = e.aliases ?? const [],
      equipment = e.equipment?.value,
      muscles = e.muscles ?? const [];

  final ExerciseItem? own;
  final CatalogExerciseItem? starter;
  final String name;
  final List<String> aliases;
  final String? equipment;
  final List<ExerciseMuscleItem> muscles;

  /// The group of its first primary muscle, or '' when it has none.
  String get group =>
      muscles.where((m) => m.role?.value == 'PRIMARY').firstOrNull?.groupKey ??
      '';

  bool matches(String q) =>
      name.toLowerCase().contains(q) ||
      aliases.any((a) => a.toLowerCase().contains(q));

  bool isNamed(String q) =>
      name.toLowerCase() == q || aliases.any((a) => a.toLowerCase() == q);
}

/// The picker's rows: grouped by [order], and whether to offer adding the
/// searched name.
/// The one list of a picker for a session type's exercises.
const _ofType = 'type';

typedef _PickerList = ({
  bool empty,
  Map<String, List<_Choice>> byGroup,
  List<String> order,
  bool offerNew,
});

/// Pick an exercise for a block (FR-TRN-06): your library and the starter
/// library together, grouped by muscle group, with search and filters for
/// muscle group, equipment and the ones in your recent blocks. When nothing
/// matches a search, the exercise can be added there and then. Pops with the
/// [ExerciseItem] in your library.
///
/// With [sessionTypeId], for a session whose type records no weight, it
/// lists only your exercises of that type, with no starters or muscle and
/// equipment filters, which are for weights (FR-TRN-40).
class ExercisePicker extends ConsumerStatefulWidget {
  const ExercisePicker({super.key, this.sessionTypeId});

  final String? sessionTypeId;

  @override
  ConsumerState<ExercisePicker> createState() => _ExercisePickerState();
}

class _ExercisePickerState extends ConsumerState<ExercisePicker> {
  String _query = '';
  String? _group;
  String? _equipment;
  bool _recent = false;
  String? _adding;

  Future<void> _pickStarter(CatalogExerciseItem e) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final navigator = Navigator.of(context);
    setState(() => _adding = e.key);
    try {
      final added = await ref
          .read(apiProvider)
          .training
          .postExercisesCatalogByKey(key: e.key!);
      ref
        ..invalidate(exercisesProvider)
        ..invalidate(catalogProvider);
      navigator.pop(added);
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
      if (mounted) setState(() => _adding = null);
    }
  }

  Future<void> _addNew(String name) async {
    final navigator = Navigator.of(context);
    final created = await context.push<ExerciseItem>(
      AppRoutes.trainExerciseNewNamed(name),
    );
    if (created != null && mounted) navigator.pop(created);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final scoped = widget.sessionTypeId != null;
    final catalog = scoped ? null : ref.watch(catalogProvider).value;
    final groups = scoped
        ? const <MuscleGroupItem>[]
        : ref.watch(musclesProvider).value ?? const <MuscleGroupItem>[];
    final list = _list(catalog, groups);
    return SafeArea(
      child: SizedBox(
        height: MediaQuery.sizeOf(context).height * 0.85,
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 16, 16, 8),
              child: TextField(
                autofocus: true,
                textCapitalization: TextCapitalization.words,
                decoration: InputDecoration(
                  prefixIcon: const Icon(LucideIcons.search),
                  hintText: l10n.trainSearchExercises,
                ),
                onChanged: (t) => setState(() => _query = t),
              ),
            ),
            if (!scoped) ..._filters(l10n, groups),
            Expanded(child: _results(l10n, list, groups, catalog)),
          ],
        ),
      ),
    );
  }

  /// What the search and filters leave, grouped and in order.
  _PickerList _list(
    CatalogExercisesResponse? catalog,
    List<MuscleGroupItem> groups,
  ) {
    final typeId = widget.sessionTypeId;
    final own = [
      for (final e
          in ref.watch(exercisesProvider).value ?? const <ExerciseItem>[])
        if (typeId == null || e.sessionTypeId == typeId) e,
    ];
    final recent = _recentIds();
    final all = [
      for (final e in own) _Choice.own(e),
      if (!_recent)
        for (final e in catalog?.exercises ?? const <CatalogExerciseItem>[])
          _Choice.starter(e),
    ];
    final q = _query.trim().toLowerCase();
    final shown = all.where((c) => _keeps(c, q, recent)).toList();
    if (_recent) {
      shown.sort(
        (a, b) =>
            recent.indexOf(a.own!.id!).compareTo(recent.indexOf(b.own!.id!)),
      );
    } else {
      shown.sort(
        (a, b) => a.name.toLowerCase().compareTo(b.name.toLowerCase()),
      );
    }
    if (typeId != null) {
      // One list, under no heading: muscle groups are for weights.
      return (
        empty: shown.isEmpty,
        byGroup: {_ofType: shown},
        order: const [_ofType],
        offerNew: false,
      );
    }
    final byGroup = <String, List<_Choice>>{};
    for (final c in shown) {
      byGroup.putIfAbsent(_recent ? 'recent' : c.group, () => []).add(c);
    }
    return (
      empty: shown.isEmpty,
      byGroup: byGroup,
      order: _groupOrder(groups, byGroup),
      offerNew: q.isNotEmpty && !all.any((c) => c.isNamed(q)),
    );
  }

  /// The exercises in your blocks, newest block first, so the most recently
  /// planned exercises rank first.
  List<String> _recentIds() {
    final blocks = ref.watch(blocksProvider).value ?? const <BlockItem>[];
    return <String>[
      for (final b in blocks)
        for (final s in b.sessions ?? const <SessionItem>[])
          for (final e in s.exercises ?? const <TemplateExerciseItem>[])
            ?e.exerciseId,
    ];
  }

  /// Whether a choice passes the search and the filters.
  bool _keeps(_Choice c, String q, List<String> recent) {
    if (q.isNotEmpty && !c.matches(q)) return false;
    if (_group != null && !c.muscles.any((m) => m.groupKey == _group)) {
      return false;
    }
    if (_equipment != null && c.equipment != _equipment) return false;
    if (_recent && !recent.contains(c.own?.id)) return false;
    return true;
  }

  /// The groups in order, then any group the muscles list doesn't know yet,
  /// then exercises with no muscles.
  List<String> _groupOrder(
    List<MuscleGroupItem> groups,
    Map<String, List<_Choice>> byGroup,
  ) {
    if (_recent) return ['recent'];
    final known = [for (final g in groups) g.key ?? ''];
    return [
      ...known,
      ...byGroup.keys.where((k) => k.isNotEmpty && !known.contains(k)),
      '',
    ];
  }

  /// The rows of chips: recently used and the muscle groups, then equipment.
  List<Widget> _filters(AppLocalizations l10n, List<MuscleGroupItem> groups) {
    Widget chip(String label, bool selected, VoidCallback onTap) => Padding(
      padding: const EdgeInsets.only(right: 6),
      child: FilterChip(
        label: Text(label),
        selected: selected,
        onSelected: (_) => onTap(),
      ),
    );
    Widget row(List<Widget> chips) => SizedBox(
      height: TokenLayout.minTouchTarget,
      child: ListView(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: 16),
        children: chips,
      ),
    );
    return [
      row([
        chip(
          l10n.trainRecentlyUsed,
          _recent,
          () => setState(() => _recent = !_recent),
        ),
        for (final g in groups)
          chip(
            g.name ?? '',
            _group == g.key,
            () => setState(() => _group = _group == g.key ? null : g.key),
          ),
      ]),
      row([
        for (final (value, _) in equipmentKinds)
          chip(
            equipmentLabel(l10n, value),
            _equipment == value,
            () =>
                setState(() => _equipment = _equipment == value ? null : value),
          ),
      ]),
    ];
  }

  Widget _results(
    AppLocalizations l10n,
    _PickerList list,
    List<MuscleGroupItem> groups,
    CatalogExercisesResponse? catalog,
  ) {
    final muted = TokenText.caption.copyWith(
      fontSize: 12,
      color: TokenColors.textMuted,
    );
    return ListView(
      padding: const EdgeInsets.only(bottom: 16),
      children: [
        if (list.empty)
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 24, 16, 8),
            child: Text(
              l10n.trainNoExercises,
              textAlign: TextAlign.center,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ),
        if (list.offerNew && list.empty) _addTile(l10n, _query.trim()),
        for (final key in list.order)
          if (list.byGroup[key] case final items?) ...[
            if (key != _ofType)
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 14, 16, 4),
                child: SectionLabel(_groupName(l10n, key, groups)),
              ),
            for (final c in items) _tile(l10n, c),
          ],
        if (list.offerNew && !list.empty) _addTile(l10n, _query.trim()),
        if (catalog?.credit case final credit? when !_recent)
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 16, 16, 0),
            child: Text(credit, style: muted),
          ),
      ],
    );
  }

  String _groupName(
    AppLocalizations l10n,
    String key,
    List<MuscleGroupItem> groups,
  ) {
    if (key == 'recent') return l10n.trainRecentlyUsed;
    if (key.isEmpty) return l10n.trainNoMuscles;
    return groups.where((g) => g.key == key).firstOrNull?.name ?? key;
  }

  Widget _tile(AppLocalizations l10n, _Choice c) {
    final starter = c.starter;
    return ListTile(
      minTileHeight: 52,
      title: Text(c.name),
      subtitle: Text(
        [
          equipmentLabel(l10n, c.equipment),
          ...c.muscles
              .where((m) => m.role?.value == 'PRIMARY')
              .map((m) => m.name ?? ''),
        ].join(' · '),
      ),
      trailing: starter == null
          ? null
          : _adding == starter.key
          ? const SizedBox.square(
              dimension: 20,
              child: CircularProgressIndicator(strokeWidth: 2),
            )
          : Icon(
              LucideIcons.plus,
              size: 18,
              color: TokenColors.textMuted,
              semanticLabel: l10n.trainAddsToLibrary,
            ),
      onTap: _adding != null
          ? null
          : starter == null
          ? () => Navigator.of(context).pop(c.own)
          : () => _pickStarter(starter),
    );
  }

  Widget _addTile(AppLocalizations l10n, String name) => ListTile(
    minTileHeight: 52,
    leading: const Icon(LucideIcons.plus),
    title: Text(l10n.trainAddNamedExercise(name)),
    subtitle: Text(l10n.trainAddNamedExerciseHint),
    onTap: () => _addNew(name),
  );
}
