import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import 'clinician_plan.dart';
import 'exercise_picker.dart';
import 'library_providers.dart';
import 'session_kinds_providers.dart';
import 'session_type_picker.dart';
import 'set_quantities.dart';
import 'stepper_field.dart';
import 'train_format.dart';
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
    this.startLoad,
    this.superset = false,
    this.notes = '',
    this.records = const {SetQuantity.weight, SetQuantity.reps},
    this.targetSeconds,
    this.targetMeters,
    this.targetCount,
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

  /// Kept as they were saved, so an edit or a copy doesn't lose them.
  final num? startLoad;
  final bool superset;
  final String notes;

  /// What the exercise's sets record (FR-TRN-40).
  final Set<SetQuantity> records;

  /// What each set aims for, where the exercise records a time, a distance
  /// or a count. With the sets as rounds and the rest between them, these
  /// make intervals: 1 minute on, 90 seconds off, eight times (FR-TRN-42).
  int? targetSeconds;
  num? targetMeters;
  int? targetCount;

  bool get weightAndReps => isWeightAndReps(records);

  /// The most sets: 6 of weight and reps (D19), 30 rounds otherwise.
  int get maxSets => weightAndReps ? 6 : 30;

  /// The same place in the session, with sets, reps and rest kept, now
  /// planned for [exercise].
  _Item withExercise(ExerciseItem exercise) => _Item(
    id: id,
    exerciseId: exercise.id!,
    name: exercise.name ?? name,
    rule: WeightRule.parse(exercise.weightRule?.value),
    defaultRest: exercise.defaultRestSeconds ?? defaultRest,
    sets: sets,
    repMin: repMin,
    repMax: repMax,
    rest: rest,
    startLoad: startLoad,
    superset: superset,
    notes: notes,
    records: _recordsOf(exercise),
    targetSeconds: _recordsOf(exercise).contains(SetQuantity.time)
        ? targetSeconds
        : null,
    targetMeters: _recordsOf(exercise).contains(SetQuantity.distance)
        ? targetMeters
        : null,
    targetCount: _recordsOf(exercise).contains(SetQuantity.count)
        ? targetCount
        : null,
  );

  /// The same exercise and settings, as a new item.
  _Item copy() => _Item(
    exerciseId: exerciseId,
    name: name,
    rule: rule,
    defaultRest: defaultRest,
    sets: sets,
    repMin: repMin,
    repMax: repMax,
    rest: rest,
    startLoad: startLoad,
    superset: superset,
    notes: notes,
    records: records,
    targetSeconds: targetSeconds,
    targetMeters: targetMeters,
    targetCount: targetCount,
  );

  Map<String, Object?> toJson() => {
    'id': ?id,
    'exerciseId': exerciseId,
    'sets': sets,
    'repMin': repMin,
    'repMax': repMax,
    'restSeconds': ?rest,
    'startLoad': ?startLoad,
    if (superset) 'supersetWithNext': true,
    if (notes.isNotEmpty) 'notes': notes,
    // As saved, or as the plan gave them: a draft doesn't say what its
    // exercises record, and a clinician's plan is kept exactly.
    'targetSeconds': ?targetSeconds,
    'targetMeters': ?targetMeters,
    'targetCount': ?targetCount,
  };
}

/// What [exercise]'s sets record, from the library.
Set<SetQuantity> _recordsOf(ExerciseItem? exercise) => quantitiesNamed([
  for (final r in exercise?.records ?? const <ExerciseItemRecordsItem>[])
    r.value,
]);

class _Session {
  _Session({
    this.id,
    required this.name,
    this.typeId,
    List<_Item>? items,
    this.setBy,
    this.setOn,
    this.reviewOn,
  }) : items = items ?? [];

  final String? id;
  String name;

  /// Its session type (FR-TRN-39); null for what Train always was.
  String? typeId;
  final List<_Item> items;

  /// Who set it, when it's a clinician's plan (FR-TRN-43), and the days it
  /// was set and is next reviewed, as yyyy-mm-dd.
  String? setBy;
  String? setOn;
  String? reviewOn;

  /// Said not to be a clinician's plan, so the builder stops asking.
  bool notClinician = false;

  bool get clinician => setBy != null;

  Map<String, Object?>? get planJson => setBy == null
      ? null
      : {'setBy': setBy, 'setOn': ?setOn, 'reviewOn': ?reviewOn};
}

/// A copy's name: the original's with a number, "… 2", or the next one
/// when it already ends in a number ("Block 4" makes "Block 5").
@visibleForTesting
String blockCopyName(String name) {
  final numbered = RegExp(r'^(.*\S) (\d+)$').firstMatch(name.trim());
  final (base, n) = numbered == null
      ? (name.trim(), 2)
      : (numbered.group(1)!, int.parse(numbered.group(2)!) + 1);
  final suffix = ' $n';
  final room = 60 - suffix.length;
  return '${base.length > room ? base.substring(0, room).trimRight() : base}'
      '$suffix';
}

/// The block builder (FR-TRN-04 to FR-TRN-06): sessions × weeks, each session
/// an ordered list of exercises with 1 to 6 sets, a rep range and a rest. The
/// steppers are 44 px, larger than the mockup's.
///
/// A new block starts by choosing a standard split (FR-TRN-23), which fills in
/// the sessions and exercises and names the block after the split, or from
/// scratch, when the block is named after its sessions until you name it, or
/// as a copy of one of your blocks (FR-TRN-24). A saved block open here can be
/// copied as a new one too. Or it starts from a block the coach built from
/// a short interview (FR-TRN-35), filled in the same way as a split.
class BlockBuilderScreen extends ConsumerStatefulWidget {
  const BlockBuilderScreen({super.key, this.blockId, this.coachDraft});

  /// The block to edit; null starts a new one.
  final String? blockId;

  /// A new block the coach built (FR-TRN-35), to fill in, unsaved.
  final BlockDraft? coachDraft;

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

  /// The name of the block this is a copy of, when it's known.
  String? _copiedFromName;

  /// The name the block was saved with.
  String _savedName = '';
  ApiProblem? _error;

  /// The block being edited; null for a new one, including a copy.
  late String? _blockId = widget.blockId;

  /// For a new block while another is running: start it now, ending that one.
  bool _startNow = true;

  /// A new block shows the splits to start from first.
  late bool _choosing = widget.blockId == null && widget.coachDraft == null;

  /// The block on screen came from the coach (FR-TRN-35).
  late bool _fromCoach = widget.coachDraft != null;

  /// The split being filled in.
  String? _drafting;

  /// Once you've named the block yourself, it keeps your name.
  bool _nameTouched = false;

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
        if (widget.coachDraft case final draft?) {
          _fillDraft(draft, l10n.trainNewBlockName, l10n);
        }
        _loaded = true;
      });
      return;
    }
    _nameTouched = true;
    try {
      final api = ref.read(apiProvider).training;
      final block = await api.getBlocksById(id: widget.blockId!);
      final library = {
        for (final e in await ref.read(exercisesProvider.future)) e.id: e,
      };
      setState(() {
        _fill(block, library, l10n);
        _savedName = block.name ?? '';
        _copiedFrom = block.copiedFromBlockId;
        _loaded = true;
      });
    } on Object catch (error) {
      setState(() => _error = ApiProblem.from(error));
    }
  }

  /// Puts [block]'s weeks, sessions and exercises in the builder. For a copy
  /// they carry no ids, so saving makes new ones.
  void _fill(
    BlockItem block,
    Map<String?, ExerciseItem> library,
    AppLocalizations l10n, {
    bool asCopy = false,
  }) {
    _name.text = block.name ?? '';
    _weeks = block.weeks ?? 4;
    _sessions.clear();
    for (final s in block.sessions ?? const <SessionItem>[]) {
      _sessions.add(
        _Session(
          id: asCopy ? null : s.id,
          name: s.name ?? '',
          typeId: s.sessionTypeId,
          setBy: s.clinicianPlan?.setBy,
          setOn: s.clinicianPlan?.setOn,
          reviewOn: s.clinicianPlan?.reviewOn,
          items: [
            for (final e in s.exercises ?? const <TemplateExerciseItem>[])
              _Item(
                id: asCopy ? null : e.id,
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
                startLoad: e.startLoad,
                superset: e.supersetWithNext ?? false,
                notes: e.notes ?? '',
                records: _recordsOf(library[e.exerciseId]),
                targetSeconds: e.targetSeconds,
                targetMeters: e.targetMeters,
                targetCount: e.targetCount,
              ),
          ],
        ),
      );
    }
    if (_sessions.isEmpty) {
      _sessions.add(_Session(name: l10n.trainSessionN(1)));
    }
    _selected = 0;
    _expanded = null;
  }

  /// Fills a new block in as a copy of [block] (FR-TRN-24). Nothing is saved
  /// until you save it.
  Future<void> _copyFrom(BlockItem block) async {
    final l10n = AppLocalizations.of(context);
    final library = {
      for (final e in await ref.read(exercisesProvider.future)) e.id: e,
    };
    if (!mounted) return;
    setState(() {
      _fill(block, library, l10n, asCopy: true);
      _name.text = blockCopyName(block.name ?? l10n.trainNewBlockName);
      _nameTouched = true;
      _copiedFrom = block.id;
      _copiedFromName = block.name;
      _fromCoach = false;
      _choosing = false;
    });
  }

  /// Turns the block open here into a new one, copied from it (FR-TRN-24).
  /// What's on screen goes into the copy; the original stays as it was saved.
  void _copyAsNew() {
    setState(() {
      final sessions = [
        for (final s in _sessions)
          _Session(
            name: s.name,
            typeId: s.typeId,
            items: [for (final e in s.items) e.copy()],
            setBy: s.setBy,
            setOn: s.setOn,
            reviewOn: s.reviewOn,
          ),
      ];
      _sessions
        ..clear()
        ..addAll(sessions);
      _copiedFrom = _blockId;
      _copiedFromName = _savedName;
      _fromCoach = false;
      _name.text = blockCopyName(_savedName);
      _nameTouched = true;
      _blockId = null;
      _startNow = true;
      _selected = 0;
      _expanded = null;
    });
  }

  /// Fills the block in from a split, named after it.
  Future<void> _startFrom(SplitTemplateItem template) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() => _drafting = template.key);
    try {
      final draft = await ref
          .read(apiProvider)
          .training
          .postBlocksTemplatesByKeyDraft(key: template.key!);
      ref.invalidate(exercisesProvider);
      setState(() {
        _fillDraft(draft, template.name ?? '', l10n);
        _fromCoach = false;
      });
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    } finally {
      if (mounted) setState(() => _drafting = null);
    }
  }

  /// Fills the block in from [draft], a split's or the coach's, named after
  /// it. Nothing is saved until you save it.
  void _fillDraft(
    BlockDraft draft,
    String fallbackName,
    AppLocalizations l10n,
  ) {
    _name.text = draft.name ?? fallbackName;
    _nameTouched = true;
    _weeks = draft.weeks ?? 4;
    _sessions
      ..clear()
      ..addAll([
        for (final s in draft.sessions ?? const <BlockDraftSession>[])
          _Session(
            name: s.name ?? '',
            typeId: s.sessionTypeId,
            // A clinician's plan the draft kept exactly (FR-TRN-43).
            setBy: s.clinicianPlan?.setBy,
            setOn: s.clinicianPlan?.setOn,
            reviewOn: s.clinicianPlan?.reviewOn,
            items: [
              for (final e in s.exercises ?? const <BlockDraftExercise>[])
                _Item(
                  exerciseId: e.exerciseId!,
                  name: e.exerciseName ?? '',
                  rule: WeightRule.parse(e.weightRule?.value),
                  defaultRest: e.defaultRestSeconds ?? 90,
                  sets: e.sets ?? 3,
                  repMin: e.repMin ?? 8,
                  repMax: e.repMax ?? 12,
                  rest: e.restSeconds,
                  startLoad: e.startLoad,
                  notes: e.notes ?? '',
                  targetSeconds: e.targetSeconds,
                  targetMeters: e.targetMeters,
                  targetCount: e.targetCount,
                ),
            ],
          ),
      ]);
    if (_sessions.isEmpty) {
      _sessions.add(_Session(name: l10n.trainSessionN(1)));
    }
    _selected = 0;
    _expanded = null;
    _copiedFrom = null;
    _copiedFromName = null;
    _choosing = false;
  }

  void _startFromScratch() {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _sessions
        ..clear()
        ..add(_Session(name: l10n.trainSessionN(1)));
      _weeks = 4;
      _selected = 0;
      _expanded = null;
      _nameTouched = false;
      _name.text = l10n.trainNewBlockName;
      _copiedFrom = null;
      _copiedFromName = null;
      _fromCoach = false;
      _choosing = false;
    });
  }

  /// Until you name it, a block is named after its split: its sessions'
  /// names, e.g. "Push/Pull/Legs".
  void _followSessions() {
    if (_nameTouched) return;
    final l10n = AppLocalizations.of(context);
    final named = [
      for (final (i, s) in _sessions.indexed)
        if (s.name != l10n.trainSessionN(i + 1)) s.name,
    ];
    final name = named.isEmpty ? l10n.trainNewBlockName : named.join('/');
    _name.text = name.length > 60 ? name.substring(0, 60) : name;
  }

  /// The block running now, when it isn't the one open here.
  BlockItem? _running() {
    final all = ref.read(blocksProvider).value ?? const <BlockItem>[];
    for (final b in all) {
      if (b.status == BlockItemStatus.active && b.id != _blockId) return b;
    }
    return null;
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
            'sessionTypeId': ?s.typeId,
            'exercises': [for (final e in s.items) e.toJson()],
            'clinicianPlan': ?s.planJson,
          },
      ],
      if (_blockId == null) 'copiedFromBlockId': ?_copiedFrom,
      if (_blockId == null && _running() != null) 'activate': _startNow,
    };
    setState(() => _saving = true);
    try {
      final dio = ref.read(dioProvider);
      if (_blockId == null) {
        await dio.post<Object?>(
          '/api/v1/blocks',
          data: body,
          options: securedOptions,
        );
      } else {
        await dio.put<Object?>(
          '/api/v1/blocks/$_blockId',
          data: body,
          options: securedOptions,
        );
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
    final picked = await showAppSheet<ExerciseItem>(
      context: context,
      isScrollControlled: true,
      backgroundColor: TokenColors.bgBase,
      builder: (_) => const ExercisePicker(),
    );
    if (picked == null) return;
    setState(() {
      _sessions[_selected].items.add(
        _Item(
          exerciseId: picked.id!,
          name: picked.name ?? '',
          rule: WeightRule.parse(picked.weightRule?.value),
          defaultRest: picked.defaultRestSeconds ?? 90,
          records: _recordsOf(picked),
        ),
      );
      _expanded = _sessions[_selected].items.length - 1;
    });
  }

  /// Edits [item]'s exercise, or makes a new one from it ([route]), then
  /// shows the result in its place. A copy takes the original's place in
  /// this session, keeping the sets, reps and rest.
  Future<void> _openExercise(_Item item, String route) async {
    final saved = await context.push<ExerciseItem>(route);
    if (saved == null || !mounted) return;
    final edited = saved.id == item.exerciseId;
    setState(() {
      for (final s in _sessions) {
        for (var i = 0; i < s.items.length; i++) {
          final other = s.items[i];
          // An edit shows everywhere the exercise is planned. A copy takes
          // only this item's place.
          if (edited ? other.exerciseId == saved.id : identical(other, item)) {
            s.items[i] = other.withExercise(saved);
          }
        }
      }
    });
  }

  /// Marks [session] as a clinician's plan, changes who set it and when, or
  /// says it isn't one (FR-TRN-43). Only you change it, here.
  /// Whether to ask if a new session is a clinician's plan: its category
  /// says new plans in it usually are (FR-TRN-43).
  bool _asksClinician(_Session session) {
    if (session.id != null || session.clinician || session.notClinician) {
      return false;
    }
    final kind = kindOf(
      ref.read(sessionCategoriesProvider).value ?? const [],
      session.typeId,
    );
    return kind?.category.clinicianPlans ?? false;
  }

  Future<void> _editPlan(_Session session) async {
    final result = await showAppSheet<PlanEdit>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => ClinicianPlanSheet(
        setBy: session.setBy,
        setOn: session.setOn,
        reviewOn: session.reviewOn,
      ),
    );
    if (result == null || !mounted) return;
    setState(() {
      session
        ..setBy = result.setBy
        ..setOn = result.setOn
        ..reviewOn = result.reviewOn
        ..notClinician = result.setBy == null;
    });
  }

  Future<void> _sessionMenu(int index) async {
    final l10n = AppLocalizations.of(context);
    final action = await showAppSheet<String>(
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
              leading: const Icon(LucideIcons.shapes),
              title: Text(l10n.kindsSessionType),
              subtitle: switch (kindOf(
                ref.read(sessionCategoriesProvider).value ?? const [],
                _sessions[index].typeId,
              )) {
                final kind? => Text(kind.type.name ?? ''),
                null => null,
              },
              onTap: () => Navigator.pop(context, 'type'),
            ),
            ListTile(
              leading: const Icon(LucideIcons.stethoscope),
              title: Text(l10n.planClinician),
              subtitle: _sessions[index].setBy == null
                  ? null
                  : Text(_sessions[index].setBy!),
              onTap: () => Navigator.pop(context, 'clinician'),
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
        final name = await showDialog<String>(
          context: context,
          builder: (_) => _RenameDialog(initial: _sessions[index].name),
        );
        if (name != null && name.isNotEmpty) {
          setState(() {
            _sessions[index].name = name;
            _followSessions();
          });
        }
      case 'clinician':
        await _editPlan(_sessions[index]);
      case 'type':
        final picked = await pickSessionType(
          context,
          selected: _sessions[index].typeId,
        );
        if (picked != null && mounted) {
          setState(() => _sessions[index].typeId = picked);
        }
      case 'duplicate' when _sessions.length < 7:
        setState(() {
          final s = _sessions[index];
          _sessions.insert(
            index + 1,
            _Session(
              name: '${s.name} 2',
              typeId: s.typeId,
              items: [for (final e in s.items) e.copy()],
            ),
          );
          _selected = index + 1;
          _followSessions();
        });
      case 'remove':
        setState(() {
          _sessions.removeAt(index);
          _selected = _selected.clamp(0, _sessions.length - 1);
          _expanded = null;
          _followSessions();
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
    if (_choosing) return _chooser(context);
    final session = _sessions[_selected];
    final blocks = ref.watch(blocksProvider).value ?? const <BlockItem>[];
    // Kept loaded for the session menu's type (FR-TRN-39).
    ref.watch(sessionCategoriesProvider);
    final copiedFromName =
        _copiedFromName ??
        blocks.where((b) => b.id == _copiedFrom).firstOrNull?.name;
    final running = _blockId == null ? _running() : null;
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
                                _blockId == null
                                    ? l10n.trainNewBlock
                                    : l10n.trainEditBlock,
                                style: TokenText.displayL.copyWith(
                                  fontSize: 22,
                                ),
                              ),
                              if (_fromCoach && _blockId == null)
                                Text(l10n.blockCoachBuiltWith, style: muted),
                              if (_copiedFrom != null)
                                Text(
                                  copiedFromName == null
                                      ? l10n.trainCopiedFrom
                                      : l10n.trainCopiedFromBlock(
                                          copiedFromName,
                                        ),
                                  style: muted,
                                ),
                              GestureDetector(
                                onTap: _blockId == null
                                    ? () => setState(() => _choosing = true)
                                    : _copyAsNew,
                                child: Text(
                                  _blockId == null
                                      ? l10n.trainChooseDifferentSplit
                                      : l10n.trainCopyAsNewBlock,
                                  style: muted.copyWith(
                                    color: TokenColors.accentLight,
                                  ),
                                ),
                              ),
                            ],
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 10),
                    TextField(
                      controller: _name,
                      maxLength: 60,
                      onChanged: (_) => _nameTouched = true,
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
                                _followSessions();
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
                    ClinicianPlanCard(
                      sessionId: session.id,
                      setBy: session.setBy,
                      setOn: session.setOn,
                      reviewOn: session.reviewOn,
                      asks: _asksClinician(session),
                      onEdit: () => _editPlan(session),
                      onNo: () => setState(() => session.notClinician = true),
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
                              onEdit: () => _openExercise(
                                item,
                                AppRoutes.trainExercise(item.exerciseId),
                              ),
                              onCopy: () => _openExercise(
                                item,
                                AppRoutes.trainExerciseCopyOf(item.exerciseId),
                              ),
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
              if (running != null)
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 0, 16, 8),
                  child: _StartNowSwitch(
                    value: _startNow,
                    runningName: running.name ?? '',
                    onChanged: (on) => setState(() => _startNow = on),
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

  /// The splits a new block can start from, and starting from scratch.
  Widget _chooser(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final templates = ref.watch(splitTemplatesProvider);
    final yours = ref.watch(blocksProvider).value ?? const <BlockItem>[];
    final muted = TokenText.caption.copyWith(
      fontSize: 12,
      color: TokenColors.textMuted,
    );
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        body: SafeArea(
          child: ListView(
            padding: const EdgeInsets.fromLTRB(16, 12, 16, 24),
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
                    child: Text(
                      l10n.trainNewBlock,
                      style: TokenText.displayL.copyWith(fontSize: 22),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 12),
              _CoachCard(
                onTap: _drafting == null
                    ? () => context.pushReplacement(AppRoutes.trainBlockCoach())
                    : null,
              ),
              const SizedBox(height: 16),
              if (yours.isNotEmpty) ...[
                SectionLabel(l10n.trainCopyOneOfYourBlocks),
                const SizedBox(height: 4),
                Text(l10n.trainCopyOneOfYourBlocksHint, style: muted),
                const SizedBox(height: 12),
                for (final b in yours)
                  _StartCard(
                    title: b.name ?? '',
                    sessions: [
                      for (final s in b.sessions ?? const <SessionItem>[])
                        s.name ?? '',
                    ],
                    note: l10n.trainBlockCardDetail(
                      b.weeks ?? 4,
                      _statusText(b, l10n),
                    ),
                    busy: false,
                    onTap: _drafting == null ? () => _copyFrom(b) : null,
                  ),
                const SizedBox(height: 12),
              ],
              SectionLabel(l10n.trainStartFromSplit),
              const SizedBox(height: 4),
              Text(l10n.trainStartFromSplitHint, style: muted),
              const SizedBox(height: 12),
              ...switch (templates) {
                AsyncData(:final value) => [
                  for (final t in value)
                    _StartCard(
                      title: t.name ?? '',
                      sessions: [
                        for (final s
                            in t.sessions ?? const <SplitTemplateSession>[])
                          s.name ?? '',
                      ],
                      note: t.description,
                      busy: _drafting == t.key,
                      onTap: _drafting == null ? () => _startFrom(t) : null,
                    ),
                ],
                AsyncError(:final error) => [
                  ErrorMessage(ApiProblem.from(error).message(l10n)),
                  TextButton(
                    onPressed: () => ref.invalidate(splitTemplatesProvider),
                    child: Text(l10n.tryAgain),
                  ),
                ],
                _ => [
                  const Padding(
                    padding: EdgeInsets.all(24),
                    child: Center(child: CircularProgressIndicator()),
                  ),
                ],
              },
              const SizedBox(height: 8),
              OutlinedButton.icon(
                icon: const Icon(LucideIcons.plus),
                label: Text(l10n.trainStartFromScratch),
                style: OutlinedButton.styleFrom(
                  minimumSize: const Size.fromHeight(
                    TokenLayout.minTouchTarget,
                  ),
                ),
                onPressed: _drafting == null ? _startFromScratch : null,
              ),
            ],
          ),
        ),
      ),
    );
  }

  /// "running", "planned" or "finished 12 Oct".
  static String _statusText(BlockItem block, AppLocalizations l10n) =>
      switch (block.status) {
        BlockItemStatus.active => l10n.trainBlockStatusRunning,
        BlockItemStatus.completed =>
          l10n
              .trainBlockStatusFinished(
                block.endedAt == null
                    ? ''
                    : DateFormat('d MMM').format(block.endedAt!.toLocal()),
              )
              .trim(),
        _ => l10n.trainBlockStatusPlanned,
      };
}

/// "Build it with the coach", the first way to start a new block
/// (FR-TRN-31).
class _CoachCard extends StatelessWidget {
  const _CoachCard({required this.onTap});

  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      button: true,
      child: GestureDetector(
        onTap: onTap,
        child: GlassCard(
          hero: true,
          child: Row(
            children: [
              const Icon(LucideIcons.sparkles, color: TokenColors.accentLight),
              const SizedBox(width: TokenSpace.s12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(l10n.blockCoachCardTitle, style: TokenText.title),
                    const SizedBox(height: TokenSpace.s4),
                    Text(
                      l10n.blockCoachCardBody,
                      style: TokenText.bodyS.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                  ],
                ),
              ),
              const Icon(
                LucideIcons.chevronRight,
                color: TokenColors.textMuted,
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Something a new block can start from (the `SplitCard`): a split, or one of
/// your blocks to copy. Its name, its sessions, and a muted note.
class _StartCard extends StatelessWidget {
  const _StartCard({
    required this.title,
    required this.sessions,
    required this.note,
    required this.busy,
    this.onTap,
  });

  final String title;
  final List<String> sessions;
  final String? note;
  final bool busy;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(
      fontSize: 12,
      color: TokenColors.textMuted,
    );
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
          onTap: onTap,
          child: Padding(
            padding: const EdgeInsets.all(14),
            child: Row(
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        title,
                        style: TokenText.bodyS.copyWith(
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        l10n.trainSplitSessions(
                          sessions.length,
                          sessions.join(', '),
                        ),
                        style: muted.copyWith(color: TokenColors.accentLight),
                      ),
                      if (note case final d? when d.isNotEmpty) ...[
                        const SizedBox(height: 4),
                        Text(d, style: muted),
                      ],
                    ],
                  ),
                ),
                const SizedBox(width: 8),
                if (busy)
                  const SizedBox.square(
                    dimension: 20,
                    child: CircularProgressIndicator(strokeWidth: 2),
                  )
                else
                  const Icon(LucideIcons.chevronRight, size: 18),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// On a new block while another is running: start it now, ending that one,
/// or save it as planned (FR-TRN-24).
class _StartNowSwitch extends StatelessWidget {
  const _StartNowSwitch({
    required this.value,
    required this.runningName,
    required this.onChanged,
  });

  final bool value;
  final String runningName;
  final ValueChanged<bool> onChanged;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Material(
      color: TokenColors.surfaceGlass,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        side: const BorderSide(color: TokenColors.borderGlass),
      ),
      child: SwitchListTile(
        value: value,
        onChanged: onChanged,
        title: Text(
          l10n.trainStartNow,
          style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
        ),
        subtitle: Text(
          value
              ? l10n.trainStartNowOn(runningName)
              : l10n.trainStartNowOff(runningName),
          style: TokenText.caption.copyWith(
            fontSize: 12,
            color: TokenColors.textMuted,
          ),
        ),
      ),
    );
  }
}

/// Renames a session. It owns its text controller, so the controller outlives
/// the dialog's closing animation.
class _RenameDialog extends StatefulWidget {
  const _RenameDialog({required this.initial});

  final String initial;

  @override
  State<_RenameDialog> createState() => _RenameDialogState();
}

class _RenameDialogState extends State<_RenameDialog> {
  late final _controller = TextEditingController(text: widget.initial);

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AlertDialog(
      title: Text(l10n.trainRenameSession),
      content: TextField(
        controller: _controller,
        autofocus: true,
        maxLength: 40,
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: Text(l10n.cancel),
        ),
        TextButton(
          onPressed: () => Navigator.pop(context, _controller.text.trim()),
          child: Text(l10n.trainUseNumber),
        ),
      ],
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
    required this.onEdit,
    required this.onCopy,
  });

  final int index;
  final _Item item;
  final bool expanded;
  final VoidCallback onTap;
  final VoidCallback onChanged;

  /// Opens this exercise to change it everywhere it's used.
  final VoidCallback onEdit;

  /// Starts a new exercise as a copy of this one, and plans it here instead.
  final VoidCallback onCopy;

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
                                  : _summary(l10n, item, rest),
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
                  label: item.weightAndReps
                      ? l10n.trainSetsRange
                      : l10n.trainRoundsRange,
                  child: StepperField(
                    value: '${item.sets}',
                    unit: l10n.trainSetsUnit,
                    decimal: false,
                    semanticsLabel: l10n.trainSets,
                    decreaseLabel: l10n.trainFewerSets,
                    increaseLabel: l10n.trainMoreSets,
                    onStep: (d) {
                      item.sets = (item.sets + d).clamp(1, item.maxSets);
                      onChanged();
                    },
                    onTyped: (n) {
                      item.sets = n.round().clamp(1, item.maxSets);
                      onChanged();
                    },
                  ),
                ),
                const SizedBox(height: 8),
                ..._targets(l10n, item, onChanged),
                if (item.records.contains(SetQuantity.reps))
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
                if (item.records.contains(SetQuantity.reps))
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
                const SizedBox(height: 4),
                Wrap(
                  spacing: 4,
                  children: [
                    TextButton.icon(
                      icon: const Icon(LucideIcons.pencil, size: 16),
                      label: Text(l10n.trainEditExercise),
                      onPressed: onEdit,
                    ),
                    TextButton.icon(
                      icon: const Icon(LucideIcons.copy, size: 16),
                      label: Text(l10n.trainCopyAsNew),
                      onPressed: onCopy,
                    ),
                  ],
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}

/// "3 sets · 8–12 reps · rest 90 s", or for rounds of a time, a distance
/// or a count, "8 × 1:00 · rest 90 s".
String _summary(AppLocalizations l10n, _Item item, int rest) {
  if (item.records.contains(SetQuantity.reps)) {
    return l10n.trainItemSummary(item.sets, item.repMin, item.repMax, rest);
  }
  final each = [
    if (item.records.contains(SetQuantity.distance) &&
        item.targetMeters != null)
      TrainFormat.distance(item.targetMeters),
    if (item.records.contains(SetQuantity.time) && item.targetSeconds != null)
      TrainFormat.clock(Duration(seconds: item.targetSeconds!)),
    if (item.records.contains(SetQuantity.count) && item.targetCount != null)
      '${item.targetCount}',
  ];
  return each.isEmpty
      ? l10n.trainRoundsSummaryPlain(item.sets, rest)
      : l10n.trainRoundsSummary(item.sets, each.join(' · '), rest);
}

/// What each set aims for, for an exercise that records a time, a distance
/// or a count (FR-TRN-42). Left empty, the set runs as long as you go.
List<Widget> _targets(
  AppLocalizations l10n,
  _Item item,
  VoidCallback onChanged,
) => [
  if (item.records.contains(SetQuantity.time)) ...[
    _Labelled(
      label: l10n.trainEachTime,
      child: StepperField(
        value: item.targetSeconds == null
            ? '–'
            : TrainFormat.clock(Duration(seconds: item.targetSeconds!)),
        unit: l10n.trainSeconds15,
        decimal: false,
        semanticsLabel: l10n.trainEachTime,
        decreaseLabel: l10n.trainLessTime,
        increaseLabel: l10n.trainMoreTime,
        onStep: (d) {
          final now = item.targetSeconds ?? 60;
          item.targetSeconds = (item.targetSeconds == null ? now : now + d * 15)
              .clamp(15, 86400);
          onChanged();
        },
        onTyped: (n) {
          item.targetSeconds = n.round() <= 0
              ? null
              : n.round().clamp(1, 86400);
          onChanged();
        },
      ),
    ),
    const SizedBox(height: 8),
  ],
  if (item.records.contains(SetQuantity.distance)) ...[
    _Labelled(
      label: l10n.trainEachDistance,
      child: StepperField(
        value: item.targetMeters == null
            ? '–'
            : '${item.targetMeters!.round()}',
        unit: l10n.trainMetres,
        decimal: false,
        semanticsLabel: l10n.trainEachDistance,
        decreaseLabel: l10n.trainDecreaseDistance,
        increaseLabel: l10n.trainIncreaseDistance,
        onStep: (d) {
          final now = item.targetMeters ?? 400;
          item.targetMeters = (item.targetMeters == null ? now : now + d * 100)
              .clamp(100, 1000000);
          onChanged();
        },
        onTyped: (n) {
          item.targetMeters = n <= 0 ? null : n.clamp(1, 1000000);
          onChanged();
        },
      ),
    ),
    const SizedBox(height: 8),
  ],
  if (item.records.contains(SetQuantity.count)) ...[
    _Labelled(
      label: l10n.trainEachCount,
      child: StepperField(
        value: '${item.targetCount ?? '–'}',
        unit: l10n.trainCount,
        decimal: false,
        semanticsLabel: l10n.trainEachCount,
        decreaseLabel: l10n.trainDecreaseCount,
        increaseLabel: l10n.trainIncreaseCount,
        onStep: (d) {
          item.targetCount = ((item.targetCount ?? 0) + d).clamp(1, 100000);
          onChanged();
        },
        onTyped: (n) {
          item.targetCount = n.round() <= 0 ? null : n.round().clamp(1, 100000);
          onChanged();
        },
      ),
    ),
    const SizedBox(height: 8),
  ],
];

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
