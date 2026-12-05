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
import 'block_plan.dart';
import 'planned_exercise_card.dart';
import 'clinician_plan.dart';
import 'exercise_picker.dart';
import 'library_providers.dart';
import 'session_kinds_providers.dart';
import 'session_type_picker.dart';
import 'stepper_field.dart';
import 'training_providers.dart';
import 'weight_rules.dart';

part 'block_builder_widgets.dart';
part 'block_builder_chooser.dart';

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
  final _sessions = <PlannedSession>[];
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
        _sessions.add(PlannedSession(name: l10n.trainSessionN(1)));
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
      _sessions.add(PlannedSession.saved(s, library, asCopy: asCopy));
    }
    if (_sessions.isEmpty) {
      _sessions.add(PlannedSession(name: l10n.trainSessionN(1)));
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
          PlannedSession(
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
          PlannedSession(
            name: s.name ?? '',
            typeId: s.sessionTypeId,
            // A clinician's plan the draft kept exactly (FR-TRN-43).
            setBy: s.clinicianPlan?.setBy,
            setOn: s.clinicianPlan?.setOn,
            reviewOn: s.clinicianPlan?.reviewOn,
            items: [
              for (final e in s.exercises ?? const <BlockDraftExercise>[])
                PlannedExercise(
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
      _sessions.add(PlannedSession(name: l10n.trainSessionN(1)));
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
        ..add(PlannedSession(name: l10n.trainSessionN(1)));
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
        PlannedExercise(
          exerciseId: picked.id!,
          name: picked.name ?? '',
          rule: WeightRule.parse(picked.weightRule?.value),
          defaultRest: picked.defaultRestSeconds ?? 90,
          records: libraryRecords(picked),
        ),
      );
      _expanded = _sessions[_selected].items.length - 1;
    });
  }

  /// Edits [item]'s exercise, or makes a new one from it ([route]), then
  /// shows the result in its place. A copy takes the original's place in
  /// this session, keeping the sets, reps and rest.
  Future<void> _openExercise(PlannedExercise item, String route) async {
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
  bool _asksClinician(PlannedSession session) {
    if (session.id != null || session.clinician || session.notClinician) {
      return false;
    }
    final kind = kindOf(
      ref.read(sessionCategoriesProvider).value ?? const [],
      session.typeId,
    );
    return kind?.category.clinicianPlans ?? false;
  }

  Future<void> _editPlan(PlannedSession session) async {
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
        await _renameSession(index);
      case 'clinician':
        await _editPlan(_sessions[index]);
      case 'type':
        await _pickType(index);
      case 'duplicate' when _sessions.length < 7:
        _duplicateSession(index);
      case 'remove':
        _removeSession(index);
    }
  }

  Future<void> _renameSession(int index) async {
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
  }

  /// Chooses the session's type (FR-TRN-39).
  Future<void> _pickType(int index) async {
    final picked = await pickSessionType(
      context,
      selected: _sessions[index].typeId,
    );
    if (picked != null && mounted) {
      setState(() => _sessions[index].typeId = picked);
    }
  }

  /// Puts a copy of the session after it, and opens the copy.
  void _duplicateSession(int index) {
    setState(() {
      final s = _sessions[index];
      _sessions.insert(
        index + 1,
        PlannedSession(
          name: '${s.name} 2',
          typeId: s.typeId,
          items: [for (final e in s.items) e.copy()],
        ),
      );
      _selected = index + 1;
      _followSessions();
    });
  }

  void _removeSession(int index) {
    setState(() {
      _sessions.removeAt(index);
      _selected = _selected.clamp(0, _sessions.length - 1);
      _expanded = null;
      _followSessions();
    });
  }

  /// Adds a session, named by its place, and opens it.
  void _addSession() {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _sessions.add(
        PlannedSession(name: l10n.trainSessionN(_sessions.length + 1)),
      );
      _selected = _sessions.length - 1;
      _expanded = null;
      _followSessions();
    });
  }

  /// The session's exercises in order: dragged to reorder, swiped away to
  /// remove, and tapped to open.
  Widget _items(AppLocalizations l10n, PlannedSession session) {
    return ReorderableListView(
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
            child: PlannedExerciseCard(
              index: i,
              item: item,
              expanded: _expanded == i,
              onTap: () =>
                  setState(() => _expanded = _expanded == i ? null : i),
              onChanged: () => setState(() {}),
              onEdit: () => _openExercise(
                item,
                AppRoutes.trainExerciseEdit(item.exerciseId),
              ),
              onCopy: () => _openExercise(
                item,
                AppRoutes.trainExerciseCopyOf(item.exerciseId),
              ),
            ),
          ),
      ],
    );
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
                    _heading(l10n, blocks),
                    const SizedBox(height: 10),
                    TextField(
                      controller: _name,
                      maxLength: 60,
                      onChanged: (_) => _nameTouched = true,
                      decoration: InputDecoration(
                        labelText: l10n.trainBlockName,
                      ),
                    ),
                    _WeeksRow(
                      weeks: _weeks,
                      onChanged: (weeks) => setState(() => _weeks = weeks),
                    ),
                    const SizedBox(height: 12),
                    ..._sessionControls(l10n, session),
                    _items(l10n, session),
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
              ..._bottom(l10n),
            ],
          ),
        ),
      ),
    );
  }

  /// The title, where the block came from, and a link to start over.
  Widget _heading(AppLocalizations l10n, List<BlockItem> blocks) {
    final copiedFromName =
        _copiedFromName ??
        blocks.where((b) => b.id == _copiedFrom).firstOrNull?.name;
    return _Heading(
      title: _blockId == null ? l10n.trainNewBlock : l10n.trainEditBlock,
      notes: [
        if (_fromCoach && _blockId == null) l10n.blockCoachBuiltWith,
        if (_copiedFrom != null)
          copiedFromName == null
              ? l10n.trainCopiedFrom
              : l10n.trainCopiedFromBlock(copiedFromName),
      ],
      link: _blockId == null
          ? l10n.trainChooseDifferentSplit
          : l10n.trainCopyAsNewBlock,
      onLink: _blockId == null
          ? () => setState(() => _choosing = true)
          : _copyAsNew,
    );
  }

  /// The sessions to pick from, the picked one's options and its plan.
  List<Widget> _sessionControls(
    AppLocalizations l10n,
    PlannedSession session,
  ) => [
    _SessionChips(
      names: [for (final s in _sessions) s.name],
      selected: _selected,
      onSelected: (i) => setState(() {
        _selected = i;
        _expanded = null;
      }),
      onMenu: _sessionMenu,
      onAdd: _sessions.length < 7 ? _addSession : null,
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
  ];

  /// Starting the block now, and saving it.
  List<Widget> _bottom(AppLocalizations l10n) {
    final running = _blockId == null ? _running() : null;
    return [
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
          onPressed: _sessions.any((s) => s.items.isNotEmpty) ? _save : null,
        ),
      ),
    ];
  }
}
