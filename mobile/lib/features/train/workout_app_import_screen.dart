import 'dart:typed_data';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../../ui/segmented.dart';
import '../log/day_data.dart';
import '../today/getting_started_card.dart';
import 'workout_app_import.dart';

/// Train → Sessions → Import from another app (FR-TRN-50): choose a CSV
/// export, see what it adds and what's already here, then import it.
class WorkoutAppImportScreen extends ConsumerStatefulWidget {
  const WorkoutAppImportScreen({super.key});

  @override
  ConsumerState<WorkoutAppImportScreen> createState() =>
      _WorkoutAppImportScreenState();
}

enum _Stage { choose, checking, preview, saving, done }

class _WorkoutAppImportScreenState
    extends ConsumerState<WorkoutAppImportScreen> {
  static const _listed = 5;

  _Stage _stage = _Stage.choose;
  Uint8List? _file;
  WorkoutCsvUnit? _unit;
  WorkoutCsvImportResult? _result;
  String? _error;
  int? _burnsLeft;
  bool _left = false;

  @override
  void initState() {
    super.initState();
    // Opening it finishes Getting started's step (D81).
    Future.microtask(ref.read(gettingStartedProvider.notifier).openedImport);
  }

  @override
  void dispose() {
    _left = true;
    super.dispose();
  }

  WorkoutAppImportApi get _api => ref.read(workoutAppImportProvider);

  Future<void> _choose() async {
    final file = await ref.read(chooseWorkoutCsvProvider)();
    if (file == null || !mounted) return;
    _file = file;
    _unit ??= await _api.defaultUnit();
    await _check();
  }

  Future<void> _check() async {
    setState(() {
      _stage = _Stage.checking;
      _error = null;
    });
    try {
      final result = await _api.check(_file!, _unit!);
      if (!mounted) return;
      setState(() {
        _result = result;
        _stage = _Stage.preview;
      });
    } on Object catch (e) {
      if (!mounted) return;
      setState(() {
        _error = ApiProblem.from(e).message(AppLocalizations.of(context));
        _stage = _Stage.choose;
      });
    }
  }

  Future<void> _import() async {
    setState(() {
      _stage = _Stage.saving;
      _error = null;
    });
    try {
      final result = await _api.load(_file!, _unit!);
      if (!mounted) return;
      ref.read(entriesChangedProvider.notifier).changed();
      setState(() {
        _result = result;
        _stage = _Stage.done;
        _burnsLeft = result.burnsPending;
      });
      if ((result.burnsPending) > 0) {
        final left = await _api.estimateBurns(
          onProgress: (remaining) {
            if (mounted) setState(() => _burnsLeft = remaining);
          },
          stop: () => _left,
        );
        if (mounted) setState(() => _burnsLeft = left ?? 0);
      }
    } on Object catch (e) {
      if (!mounted) return;
      setState(() {
        _error = ApiProblem.from(e).message(AppLocalizations.of(context));
        _stage = _Stage.preview;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final result = _result;
    final adding = result?.sessionsAdded ?? 0;
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.trainImportTitle),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s4,
            TokenLayout.screenPaddingX,
            TokenSpace.s28,
          ).clearSystemBar(context),
          children: [
            Text(
              l10n.trainImportIntro,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
            const SizedBox(height: TokenSpace.s16),
            if (_error != null) ...[
              ErrorMessage(_error!),
              const SizedBox(height: TokenSpace.s12),
            ],
            ...switch (_stage) {
              _Stage.choose => const <Widget>[],
              _Stage.checking => [_Busy(l10n.trainImportChecking)],
              _Stage.saving => [_Busy(l10n.trainImportSaving)],
              _Stage.preview => _preview(context, result!),
              _Stage.done => _done(context, result!),
            },
          ],
        ),
        bottomNavigationBar: switch (_stage) {
          _Stage.choose => BottomActionBar(
            child: FilledButton.icon(
              key: const ValueKey('trainImportChoose'),
              onPressed: _choose,
              icon: const Icon(LucideIcons.fileUp),
              label: Text(l10n.trainImportChoose),
            ),
          ),
          _Stage.preview => BottomActionBar(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                FilledButton(
                  key: const ValueKey('trainImportGo'),
                  onPressed: adding > 0 ? _import : null,
                  child: Text(l10n.trainImportGo(adding)),
                ),
                TextButton(
                  onPressed: _choose,
                  child: Text(l10n.trainImportChooseAnother),
                ),
              ],
            ),
          ),
          _Stage.done => BottomActionBar(
            child: FilledButton(
              onPressed: context.pop,
              child: Text(MaterialLocalizations.of(context).closeButtonLabel),
            ),
          ),
          _ => null,
        },
      ),
    );
  }

  String _day(String? iso) {
    final day = iso == null ? null : DateTime.tryParse(iso);
    return day == null ? '' : DateFormat('d MMM yyyy').format(day);
  }

  List<Widget> _preview(BuildContext context, WorkoutCsvImportResult result) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final duplicates = result.duplicates;
    final duplicateCount = result.duplicateCount;
    final exercises = result.exercises;
    final leftOut = result.leftOut;
    return [
      _summary(l10n, result, muted),
      if (result.unitFromFile != true) ..._unitChoice(l10n, muted),
      if (duplicateCount > 0)
        ..._duplicates(l10n, duplicates, duplicateCount, muted),
      if (exercises.isNotEmpty) ..._exercises(l10n, exercises),
      if (leftOut.isNotEmpty) ...[
        const SizedBox(height: TokenSpace.s16),
        SectionLabel(l10n.trainImportLeftOut),
        const SizedBox(height: TokenSpace.s8),
        for (final line in leftOut)
          Padding(
            padding: const EdgeInsets.only(bottom: TokenSpace.s4),
            child: Text(line, style: muted),
          ),
      ],
    ];
  }

  /// How many sessions and sets it adds, and the dates they span.
  Widget _summary(
    AppLocalizations l10n,
    WorkoutCsvImportResult result,
    TextStyle muted,
  ) {
    final adding = result.sessionsAdded;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            adding > 0
                ? l10n.trainImportSummary(adding, result.setsAdded)
                : l10n.trainImportNothing,
            key: const ValueKey('trainImportSummary'),
            style: TokenText.title,
          ),
          if (adding > 0) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(
              l10n.trainImportSpan(_day(result.first), _day(result.last)),
              style: muted,
            ),
          ],
        ],
      ),
    );
  }

  /// The unit the file's weights are in, when the file doesn't say.
  List<Widget> _unitChoice(AppLocalizations l10n, TextStyle muted) => [
    const SizedBox(height: TokenSpace.s16),
    SectionLabel(l10n.trainImportUnit),
    const SizedBox(height: TokenSpace.s8),
    Segmented<WorkoutCsvUnit>(
      semanticLabel: l10n.trainImportUnit,
      segments: [
        (WorkoutCsvUnit.kg, l10n.trainImportKg),
        (WorkoutCsvUnit.lb, l10n.trainImportLb),
      ],
      selected: _unit ?? WorkoutCsvUnit.kg,
      onSelected: (unit) {
        if (unit == _unit) return;
        _unit = unit;
        _check();
      },
    ),
    const SizedBox(height: TokenSpace.s4),
    Text(l10n.trainImportUnitHint, style: muted),
  ];

  /// Sessions already logged, which it leaves out.
  List<Widget> _duplicates(
    AppLocalizations l10n,
    List<WorkoutCsvDuplicate> duplicates,
    int duplicateCount,
    TextStyle muted,
  ) => [
    const SizedBox(height: TokenSpace.s16),
    SectionLabel(l10n.trainImportDuplicates(duplicateCount)),
    const SizedBox(height: TokenSpace.s8),
    for (final d in duplicates.take(_listed))
      _Line(
        title: '${_day(d.date)} · ${d.name ?? ''}',
        detail: d.matched == null
            ? null
            : d.reason == WorkoutCsvDuplicateReason.logged
            ? l10n.trainImportDuplicateLogged(d.matched!)
            : l10n.trainImportDuplicateInTrain(d.matched!),
      ),
    if (duplicateCount > _listed)
      Text(
        l10n.trainImportDuplicateMore(duplicateCount - _listed),
        style: muted,
      ),
  ];

  /// Each exercise, and whether it's one you have, from the library or new.
  List<Widget> _exercises(
    AppLocalizations l10n,
    List<WorkoutCsvExercise> exercises,
  ) => [
    const SizedBox(height: TokenSpace.s16),
    SectionLabel(l10n.trainImportExercises),
    const SizedBox(height: TokenSpace.s8),
    for (final e in exercises)
      _Line(
        title: '${e.name ?? ''} · ${l10n.trainImportSets(e.sets)}',
        detail: switch (e.source) {
          WorkoutCsvExerciseSource.existing => l10n.trainImportExisting(
            e.matched ?? e.name ?? '',
          ),
          WorkoutCsvExerciseSource.library2 => l10n.trainImportLibrary(
            e.matched ?? e.name ?? '',
          ),
          _ => l10n.trainImportNew,
        },
      ),
  ];

  List<Widget> _done(BuildContext context, WorkoutCsvImportResult result) {
    final l10n = AppLocalizations.of(context);
    final left = _burnsLeft ?? 0;
    return [
      GlassCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              l10n.trainImportDone(result.sessionsAdded),
              key: const ValueKey('trainImportDone'),
              style: TokenText.title,
            ),
            const SizedBox(height: TokenSpace.s4),
            Text(
              left > 0
                  ? l10n.trainImportBurns(left)
                  : l10n.trainImportBurnsDone,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ),
      ),
    ];
  }
}

class _Busy extends StatelessWidget {
  const _Busy(this.label);

  final String label;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s24),
      child: Column(
        children: [
          const CircularProgressIndicator(),
          const SizedBox(height: TokenSpace.s12),
          Text(label, style: TokenText.bodyS),
        ],
      ),
    );
  }
}

class _Line extends StatelessWidget {
  const _Line({required this.title, this.detail});

  final String title;
  final String? detail;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: TokenSpace.s8),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(title, style: TokenText.body),
          if (detail != null)
            Text(
              detail!,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
        ],
      ),
    );
  }
}
