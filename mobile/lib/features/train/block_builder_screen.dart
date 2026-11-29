import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import 'exercise_library_screen.dart';
import 'library_providers.dart';
import 'stepper_field.dart';
import 'training_providers.dart';
import 'weight_rules.dart';

/// One exercise in a session being built.
class _Item {
  _Item({
    this.id,
    required this.exerciseId,
    required this.name,
    required this.rule,
    required this.defaultRest,
    this.sets = 3,
    this.repMin = 8,
    this.repMax = 12,
    this.rest,
  });

  final String? id;
  final String exerciseId;
  final String name;
  final WeightRule rule;
  final int defaultRest;
  int sets;
  int repMin;
  int repMax;

  /// Null for the exercise's default.
  int? rest;

  _Item copy() => _Item(
    exerciseId: exerciseId,
    name: name,
    rule: rule,
    defaultRest: defaultRest,
    sets: sets,
    repMin: repMin,
    repMax: repMax,
    rest: rest,
  );

  Map<String, Object?> toJson() => {
    'id': ?id,
    'exerciseId': exerciseId,
    'sets': sets,
    'repMin': repMin,
    'repMax': repMax,
    'restSeconds': ?rest,
  };
}

class _Session {
  _Session({this.id, required this.name, List<_Item>? items})
    : items = items ?? [];

  final String? id;
  String name;
  final List<_Item> items;
}

/// The block builder (FR-TRN-04 to FR-TRN-06): sessions × weeks, each session
/// an ordered list of exercises with 1 to 6 sets, a rep range and a rest. The
/// steppers are 44 px, larger than the mockup's.
class BlockBuilderScreen extends ConsumerStatefulWidget {
  const BlockBuilderScreen({super.key, this.blockId});

  /// The block to edit; null starts a new one.
  final String? blockId;

  @override
  ConsumerState<BlockBuilderScreen> createState() => _BlockBuilderScreenState();
}

class _BlockBuilderScreenState extends ConsumerState<BlockBuilderScreen> {
  final _name = TextEditingController();
  int _weeks = 4;
  final _sessions = <_Session>[];
  int _selected = 0;
  int? _expanded;
  bool _loaded = false;
  bool _saving = false;
  String? _copiedFrom;
  ApiProblem? _error;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) => _load());
  }

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    final l10n = AppLocalizations.of(context);
    if (widget.blockId == null) {
      setState(() {
        _name.text = l10n.trainNewBlockName;
        _sessions.add(_Session(name: l10n.trainSessionN(1)));
        _loaded = true;
      });
      return;
    }
    try {
      final api = ref.read(apiProvider).training;
      final block = await api.getBlocksById(id: widget.blockId!);
      final library = {
        for (final e in await ref.read(exercisesProvider.future)) e.id: e,
      };
      setState(() {
        _name.text = block.name ?? '';
        _weeks = block.weeks ?? 4;
        _copiedFrom = block.copiedFromBlockId;
        for (final s in block.sessions ?? const <SessionItem>[]) {
          _sessions.add(
            _Session(
              id: s.id,
              name: s.name ?? '',
              items: [
                for (final e in s.exercises ?? const <TemplateExerciseItem>[])
                  _Item(
                    id: e.id,
                    exerciseId: e.exerciseId!,
                    name: e.exerciseName ?? '',
                    rule: WeightRule.parse(e.weightRule?.value),
                    defaultRest:
                        library[e.exerciseId]?.defaultRestSeconds ??
                        e.restSeconds ??
                        90,
                    sets: e.sets ?? 3,
                    repMin: e.repMin ?? 8,
                    repMax: e.repMax ?? 12,
                    rest: e.restIsDefault == true ? null : e.restSeconds,
                  ),
              ],
            ),
          );
        }
        if (_sessions.isEmpty) {
          _sessions.add(_Session(name: l10n.trainSessionN(1)));
        }
        _loaded = true;
      });
    } on Object catch (error) {
      setState(() => _error = ApiProblem.from(error));
    }
  }

  Future<void> _save() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final router = GoRouter.of(context);
    final body = {
      'name': _name.text.trim().isEmpty
          ? l10n.trainNewBlockName
          : _name.text.trim(),
      'weeks': _weeks,
      'sessions': [
        for (final s in _sessions)
          {
            'id': ?s.id,
            'name': s.name,
            'exercises': [for (final e in s.items) e.toJson()],
          },
      ],
    };
    setState(() => _saving = true);
    try {
      final dio = ref.read(dioProvider);
      if (widget.blockId == null) {
        await dio.post<Object?>('/api/v1/blocks', data: body);
      } else {
        await dio.put<Object?>('/api/v1/blocks/${widget.blockId}', data: body);
      }
      ref
        ..invalidate(blocksProvider)
        ..invalidate(nextSessionProvider);
      router.pop();
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Future<void> _addExercise() async {
    final picked = await showModalBottomSheet<ExerciseItem>(
      context: context,
      isScrollControlled: true,
      backgroundColor: TokenColors.bgBase,
      builder: (_) => const _ExercisePicker(),
    );
    if (picked == null) return;
    setState(() {
      _sessions[_selected].items.add(
        _Item(
          exerciseId: picked.id!,
          name: picked.name ?? '',
          rule: WeightRule.parse(picked.weightRule?.value),
          defaultRest: picked.defaultRestSeconds ?? 90,
        ),
      );
      _expanded = _sessions[_selected].items.length - 1;
    });
  }

  Future<void> _sessionMenu(int index) async {
    final l10n = AppLocalizations.of(context);
    final action = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: TokenColors.bgBase,
      builder: (context) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            ListTile(
              leading: const Icon(LucideIcons.pencil),
              title: Text(l10n.trainRenameSession),
              onTap: () => Navigator.pop(context, 'rename'),
            ),
            ListTile(
              leading: const Icon(LucideIcons.copy),
              title: Text(l10n.trainDuplicateSession),
              onTap: () => Navigator.pop(context, 'duplicate'),
            ),
            if (_sessions.length > 1)
              ListTile(
                leading: const Icon(LucideIcons.trash2),
                title: Text(l10n.trainRemoveSession),
                onTap: () => Navigator.pop(context, 'remove'),
              ),
          ],
        ),
      ),
    );
    if (!mounted) return;
    switch (action) {
      case 'rename':
        final controller = TextEditingController(text: _sessions[index].name);
        final name = await showDialog<String>(
          context: context,
          builder: (context) => AlertDialog(
            title: Text(l10n.trainRenameSession),
            content: TextField(
              controller: controller,
              autofocus: true,
              maxLength: 40,
            ),
            actions: [
              TextButton(
                onPressed: () => Navigator.pop(context),
                child: Text(l10n.cancel),
              ),
              TextButton(
                onPressed: () => Navigator.pop(context, controller.text.trim()),
                child: Text(l10n.trainUseNumber),
              ),
            ],
          ),
        );
        controller.dispose();
        if (name != null && name.isNotEmpty) {
          setState(() => _sessions[index].name = name);
        }
      case 'duplicate' when _sessions.length < 7:
        setState(() {
          final s = _sessions[index];
          _sessions.insert(
            index + 1,
            _Session(
              name: '${s.name} 2',
              items: [for (final e in s.items) e.copy()],
            ),
          );
          _selected = index + 1;
        });
      case 'remove':
        setState(() {
          _sessions.removeAt(index);
          _selected = _selected.clamp(0, _sessions.length - 1);
          _expanded = null;
        });
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    if (!_loaded) {
      return ScreenBackground(
        child: Scaffold(
          backgroundColor: Colors.transparent,
          body: Center(
            child: _error == null
                ? const CircularProgressIndicator()
                : Text(_error!.message(l10n)),
          ),
        ),
      );
    }
    final session = _sessions[_selected];
    final muted = TokenText.caption.copyWith(
      fontSize: 12,
      color: TokenColors.textMuted,
    );
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        body: SafeArea(
          child: Column(
            children: [
              Expanded(
                child: ListView(
                  padding: const EdgeInsets.fromLTRB(16, 12, 16, 16),
                  children: [
                    Row(
                      children: [
                        IconButton(
                          icon: const Icon(LucideIcons.x),
                          tooltip: MaterialLocalizations.of(context)
                              .closeButtonTooltip,
                          onPressed: context.pop,
                        ),
                        const SizedBox(width: 4),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                widget.blockId == null
                                    ? l10n.trainNewBlock
                                    : l10n.trainEditBlock,
                                style: TokenText.displayL.copyWith(
                                  fontSize: 22,
                                ),
                              ),
                              if (_copiedFrom != null)
                                Text(l10n.trainCopiedFrom, style: muted),
                            ],
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 10),
                    TextField(
                      controller: _name,
                      maxLength: 60,
                      decoration: InputDecoration(
                        labelText: l10n.trainBlockName,
                      ),
                    ),
                    Row(
                      children: [
                        Expanded(
                          child: Text(
                            l10n.trainWeeks,
                            style: TokenText.bodyS.copyWith(
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                        ),
                        SizedBox(
                          width: 170,
                          child: StepperField(
                            value: '$_weeks',
                            unit: l10n.trainWeeksUnit,
                            decimal: false,
                            semanticsLabel: l10n.trainWeeks,
                            decreaseLabel: l10n.trainFewerWeeks,
                            increaseLabel: l10n.trainMoreWeeks,
                            onStep: (d) => setState(
                              () => _weeks = (_weeks + d).clamp(1, 12),
                            ),
                            onTyped: (n) =>
                                setState(() => _weeks = n.round().clamp(1, 12)),
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 12),
                    SizedBox(
                      height: TokenLayout.minTouchTarget,
                      child: ListView(
                        scrollDirection: Axis.horizontal,
                        children: [
                          for (final (i, s) in _sessions.indexed)
                            Padding(
                              padding: const EdgeInsets.only(right: 6),
                              child: GestureDetector(
                                onLongPress: () => _sessionMenu(i),
                                child: ChoiceChip(
                                  label: Text(s.name),
                                  selected: i == _selected,
                                  onSelected: (_) => setState(() {
                                    _selected = i;
                                    _expanded = null;
                                  }),
                                ),
                              ),
                            ),
                          if (_sessions.length < 7)
                            IconButton(
                              icon: const Icon(LucideIcons.plus),
                              tooltip: l10n.trainAddSession,
                              onPressed: () => setState(() {
                                _sessions.add(
                                  _Session(
                                    name: l10n.trainSessionN(
                                      _sessions.length + 1,
                                    ),
                                  ),
                                );
                                _selected = _sessions.length - 1;
                                _expanded = null;
                              }),
                            ),
                        ],
                      ),
                    ),
                    Align(
                      alignment: Alignment.centerLeft,
                      child: TextButton.icon(
                        icon: const Icon(LucideIcons.ellipsis, size: 16),
                        label: Text(l10n.trainSessionOptions(session.name)),
                        onPressed: () => _sessionMenu(_selected),
                      ),
                    ),
                    ReorderableListView(
                      shrinkWrap: true,
                      physics: const NeverScrollableScrollPhysics(),
                      buildDefaultDragHandles: false,
                      onReorderItem: (from, to) => setState(() {
                        final item = session.items.removeAt(from);
                        session.items.insert(to, item);
                        _expanded = null;
                      }),
                      children: [
                        for (final (i, item) in session.items.indexed)
                          Dismissible(
                            key: ObjectKey(item),
                            direction: DismissDirection.endToStart,
                            background: Container(
                              alignment: Alignment.centerRight,
                              padding: const EdgeInsets.only(right: 20),
                              child: Icon(
                                LucideIcons.trash2,
                                color: TokenColors.statusError,
                                semanticLabel: l10n.trainRemove,
                              ),
                            ),
                            onDismissed: (_) => setState(() {
                              session.items.removeAt(i);
                              _expanded = null;
                            }),
                            child: _ItemCard(
                              index: i,
                              item: item,
                              expanded: _expanded == i,
                              onTap: () => setState(
                                () => _expanded = _expanded == i ? null : i,
                              ),
                              onChanged: () => setState(() {}),
                            ),
                          ),
                      ],
                    ),
                    const SizedBox(height: 8),
                    OutlinedButton.icon(
                      icon: const Icon(LucideIcons.plus),
                      label: Text(l10n.trainAddFromLibrary),
                      style: OutlinedButton.styleFrom(
                        minimumSize: const Size.fromHeight(
                          TokenLayout.minTouchTarget,
                        ),
                      ),
                      onPressed: _addExercise,
                    ),
                  ],
                ),
              ),
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 0, 16, 20),
                child: GradientButton(
                  label: l10n.trainSaveBlock(_sessions.length, _weeks),
                  busy: _saving,
                  onPressed: _sessions.any((s) => s.items.isNotEmpty)
                      ? _save
                      : null,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _ItemCard extends StatelessWidget {
  const _ItemCard({
    required this.index,
    required this.item,
    required this.expanded,
    required this.onTap,
    required this.onChanged,
  });

  final int index;
  final _Item item;
  final bool expanded;
  final VoidCallback onTap;
  final VoidCallback onChanged;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final rest = item.rest ?? item.defaultRest;
    final muted = TokenText.caption.copyWith(
      fontSize: 12,
      color: TokenColors.textMuted,
    );
    return Padding(
      padding: const EdgeInsets.only(bottom: 8),
      child: Material(
        color: expanded ? const Color(0x1A2E6BFF) : TokenColors.surfaceGlass,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(TokenRadius.tile),
          side: BorderSide(
            color: expanded ? const Color(0x8C7FB2FF) : TokenColors.borderGlass,
          ),
        ),
        child: Padding(
          padding: const EdgeInsets.fromLTRB(4, 4, 12, 8),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                children: [
                  ReorderableDragStartListener(
                    index: index,
                    child: SizedBox.square(
                      dimension: TokenLayout.minTouchTarget,
                      child: Icon(
                        LucideIcons.gripVertical,
                        size: 18,
                        semanticLabel: l10n.trainDragToReorder,
                      ),
                    ),
                  ),
                  Expanded(
                    child: InkWell(
                      onTap: onTap,
                      child: Padding(
                        padding: const EdgeInsets.symmetric(vertical: 6),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              item.name,
                              style: TokenText.bodyS.copyWith(
                                fontWeight: FontWeight.w600,
                              ),
                            ),
                            Text(
                              expanded
                                  ? l10n.trainCountsAs(
                                      item.rule.title(l10n).toLowerCase(),
                                    )
                                  : l10n.trainItemSummary(
                                      item.sets,
                                      item.repMin,
                                      item.repMax,
                                      rest,
                                    ),
                              style: muted,
                            ),
                          ],
                        ),
                      ),
                    ),
                  ),
                ],
              ),
              if (expanded) ...[
                const SizedBox(height: 8),
                _Labelled(
                  label: l10n.trainSetsRange,
                  child: StepperField(
                    value: '${item.sets}',
                    unit: l10n.trainSetsUnit,
                    decimal: false,
                    semanticsLabel: l10n.trainSets,
                    decreaseLabel: l10n.trainFewerSets,
                    increaseLabel: l10n.trainMoreSets,
                    onStep: (d) {
                      item.sets = (item.sets + d).clamp(1, 6);
                      onChanged();
                    },
                    onTyped: (n) {
                      item.sets = n.round().clamp(1, 6);
                      onChanged();
                    },
                  ),
                ),
                const SizedBox(height: 8),
                Row(
                  children: [
                    Expanded(
                      child: _Labelled(
                        label: l10n.trainRepsFrom,
                        child: StepperField(
                          value: '${item.repMin}',
                          unit: l10n.trainReps,
                          decimal: false,
                          semanticsLabel: l10n.trainRepsFrom,
                          decreaseLabel: l10n.trainFewerReps,
                          increaseLabel: l10n.trainMoreReps,
                          onStep: (d) {
                            item.repMin = (item.repMin + d).clamp(
                              1,
                              item.repMax,
                            );
                            onChanged();
                          },
                          onTyped: (n) {
                            item.repMin = n.round().clamp(1, item.repMax);
                            onChanged();
                          },
                        ),
                      ),
                    ),
                    const SizedBox(width: 8),
                    Expanded(
                      child: _Labelled(
                        label: l10n.trainRepsTo,
                        child: StepperField(
                          value: '${item.repMax}',
                          unit: l10n.trainReps,
                          decimal: false,
                          semanticsLabel: l10n.trainRepsTo,
                          decreaseLabel: l10n.trainFewerReps,
                          increaseLabel: l10n.trainMoreReps,
                          onStep: (d) {
                            item.repMax = (item.repMax + d).clamp(
                              item.repMin,
                              100,
                            );
                            onChanged();
                          },
                          onTyped: (n) {
                            item.repMax = n.round().clamp(item.repMin, 100);
                            onChanged();
                          },
                        ),
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 8),
                _Labelled(
                  label: l10n.trainRest,
                  child: StepperField(
                    value: '${rest}s',
                    unit: item.rest == null
                        ? l10n.trainRestDefault
                        : l10n.trainSeconds15,
                    decimal: false,
                    semanticsLabel: l10n.trainRest,
                    decreaseLabel: l10n.trainLessRest,
                    increaseLabel: l10n.trainMoreRest,
                    onStep: (d) {
                      item.rest = (rest + d * 15).clamp(0, 900);
                      onChanged();
                    },
                    onTyped: (n) {
                      item.rest = n.round().clamp(0, 900);
                      onChanged();
                    },
                  ),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}

class _Labelled extends StatelessWidget {
  const _Labelled({required this.label, required this.child});

  final String label;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Padding(
          padding: const EdgeInsets.only(left: 4, bottom: 4),
          child: Text(
            label,
            style: TokenText.caption.copyWith(
              fontSize: 12,
              color: TokenColors.textMuted,
            ),
          ),
        ),
        child,
      ],
    );
  }
}

/// Pick an exercise from the library (FR-TRN-06): search, filter by muscle
/// group or equipment, or show the ones in your recent blocks first.
class _ExercisePicker extends ConsumerStatefulWidget {
  const _ExercisePicker();

  @override
  ConsumerState<_ExercisePicker> createState() => _ExercisePickerState();
}

class _ExercisePickerState extends ConsumerState<_ExercisePicker> {
  String _query = '';
  String? _group;
  String? _equipment;
  bool _recent = false;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final exercises =
        ref.watch(exercisesProvider).value ?? const <ExerciseItem>[];
    final groups =
        ref.watch(musclesProvider).value ?? const <MuscleGroupItem>[];
    final blocks = ref.watch(blocksProvider).value ?? const <BlockItem>[];
    // Newest block first, so the most recently planned exercises rank first.
    final recent = <String>[
      for (final b in blocks)
        for (final s in b.sessions ?? const <SessionItem>[])
          for (final e in s.exercises ?? const <TemplateExerciseItem>[])
            ?e.exerciseId,
    ];
    final q = _query.toLowerCase();
    var shown = exercises.where((e) {
      if (q.isNotEmpty &&
          !(e.name ?? '').toLowerCase().contains(q) &&
          !(e.aliases ?? const []).any((a) => a.toLowerCase().contains(q))) {
        return false;
      }
      if (_group != null &&
          !(e.muscles ?? const []).any((m) => m.groupKey == _group)) {
        return false;
      }
      if (_equipment != null && e.equipment?.value != _equipment) return false;
      if (_recent && !recent.contains(e.id)) return false;
      return true;
    }).toList();
    if (_recent) {
      shown = [
        ...shown,
      ]..sort((a, b) => recent.indexOf(a.id!).compareTo(recent.indexOf(b.id!)));
    }
    Widget chip(String label, bool selected, VoidCallback onTap) => Padding(
      padding: const EdgeInsets.only(right: 6),
      child: FilterChip(
        label: Text(label),
        selected: selected,
        onSelected: (_) => onTap(),
      ),
    );
    return SafeArea(
      child: SizedBox(
        height: MediaQuery.sizeOf(context).height * 0.8,
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 16, 16, 8),
              child: TextField(
                autofocus: true,
                decoration: InputDecoration(
                  prefixIcon: const Icon(LucideIcons.search),
                  hintText: l10n.trainSearchExercises,
                ),
                onChanged: (t) => setState(() => _query = t),
              ),
            ),
            SizedBox(
              height: TokenLayout.minTouchTarget,
              child: ListView(
                scrollDirection: Axis.horizontal,
                padding: const EdgeInsets.symmetric(horizontal: 16),
                children: [
                  chip(
                    l10n.trainRecentlyUsed,
                    _recent,
                    () => setState(() => _recent = !_recent),
                  ),
                  for (final g in groups)
                    chip(
                      g.name ?? '',
                      _group == g.key,
                      () => setState(
                        () => _group = _group == g.key ? null : g.key,
                      ),
                    ),
                ],
              ),
            ),
            SizedBox(
              height: TokenLayout.minTouchTarget,
              child: ListView(
                scrollDirection: Axis.horizontal,
                padding: const EdgeInsets.symmetric(horizontal: 16),
                children: [
                  for (final (value, _) in equipmentKinds)
                    chip(
                      equipmentLabel(l10n, value),
                      _equipment == value,
                      () => setState(
                        () => _equipment = _equipment == value ? null : value,
                      ),
                    ),
                ],
              ),
            ),
            Expanded(
              child: shown.isEmpty
                  ? Center(
                      child: Text(
                        l10n.trainNoExercises,
                        style: TokenText.bodyS.copyWith(
                          color: TokenColors.textMuted,
                        ),
                      ),
                    )
                  : ListView(
                      children: [
                        for (final e in shown)
                          ListTile(
                            minTileHeight: 52,
                            title: Text(e.name ?? ''),
                            subtitle: Text(
                              [
                                equipmentLabel(l10n, e.equipment?.value),
                                ...(e.muscles ?? const []).map(
                                  (m) => m.name ?? '',
                                ),
                              ].join(' · '),
                            ),
                            onTap: () => Navigator.of(context).pop(e),
                          ),
                      ],
                    ),
            ),
          ],
        ),
      ),
    );
  }
}
