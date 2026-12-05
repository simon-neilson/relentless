import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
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
import '../../ui/task_progress.dart';
import 'import_gym_grid.dart';
import 'import_mapping_sheet.dart';
import 'imports_screen.dart';
import 'request_progress.dart';
import 'revert.dart';

/// What the screen is waiting on, so only that button spins.
enum _Busy { propose, mapping, mode, run }

/// One import, from the uploaded file to its draft (FR-BACK-06):
///
/// - which column is which: recognised (the old Diet sheet), proposed by
///   Claude, or mapped by hand, with a preview of the rows to check against
/// - how the days come in: daily totals at no cost, or itemised by Claude
///   with the estimated cost shown before it runs
/// - the run, with progress while Claude itemises in the background
/// - the draft, reviewed day by day before anything is saved
/// - a gym grid's exercises, added to Train's exercise library
/// - once saved, everything it saved put back in one go
class ImportScreen extends ConsumerStatefulWidget {
  const ImportScreen({super.key, required this.importId});

  final String importId;

  /// How often a running import is checked.
  static const pollEvery = Duration(seconds: 3);

  @override
  ConsumerState<ImportScreen> createState() => _ImportScreenState();
}

class _ImportScreenState extends ConsumerState<ImportScreen> {
  static final _aud = NumberFormat.currency(symbol: r'A$', decimalDigits: 2);

  ImportView? _job;

  /// The changesets the import's draft was saved in, once it has been.
  List<ChangesetRef> _saved = const [];
  Object? _loadError;
  String? _error;
  _Busy? _busy;
  Timer? _poll;

  /// While a run makes daily totals: the server's side of it.
  RequestFollower? _follower;

  ImportsClient get _imports => ref.read(apiProvider).imports;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _poll?.cancel();
    _follower?.stop();
    super.dispose();
  }

  Future<void> _load() async {
    try {
      _show(await _imports.getImportsById(id: widget.importId));
    } on Exception catch (error) {
      if (mounted) setState(() => _loadError = error);
    }
  }

  void _show(ImportView job) {
    if (!mounted) return;
    setState(() {
      _job = job;
      _loadError = null;
    });
    _poll?.cancel();
    if (job.status == ImportViewStatus.queued ||
        job.status == ImportViewStatus.running) {
      _poll = Timer(ImportScreen.pollEvery, _load);
    }
    if (job.draftId case final draftId?) _loadSaved(draftId);
  }

  Future<void> _loadSaved(String draftId) async {
    try {
      final draft = await ref
          .read(apiProvider)
          .drafts
          .getDraftsById(id: draftId);
      if (mounted) {
        setState(() => _saved = draft.changesets ?? const <ChangesetRef>[]);
      }
    } on Exception {
      // Without them there's just no "put back" button; the day history
      // still has each batch's Undo.
    }
  }

  /// Puts back everything the import saved, as it was just before its first
  /// batch (FR-HIST-03).
  Future<void> _putBack(List<ChangesetRef> saved) async {
    final l10n = AppLocalizations.of(context);
    final first = saved
        .map((changeset) => changeset.createdAt!)
        .reduce((a, b) => a.isBefore(b) ? a : b);
    await putBack(
      context,
      ref,
      scope: RevertScope(
        kind: RevertScopeKind.changesets,
        changesetIds: [for (final changeset in saved) changeset.id!],
      ),
      at: first.subtract(const Duration(milliseconds: 1)),
      title: l10n.importPutBackTitle,
      nothing: l10n.importPutBackNothing,
      done: l10n.importPutBackDone,
    );
  }

  Future<void> _act(_Busy busy, Future<ImportView> Function() call) async {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _busy = busy;
      _error = null;
    });
    try {
      final job = await call();
      if (!mounted) return;
      setState(() => _busy = null);
      _show(job);
    } on Exception catch (error) {
      if (!mounted) return;
      setState(() {
        _busy = null;
        _error = ApiProblem.from(error).message(l10n);
      });
    }
  }

  Future<void> _propose() => _act(
    _Busy.propose,
    () => _imports.postImportsByIdProposeMapping(id: widget.importId),
  );

  Future<void> _editMapping(ImportView job) async {
    final mapping = await editImportMapping(context, job);
    if (mapping == null || !mounted) return;
    await _act(
      _Busy.mapping,
      () => _imports.postImportsByIdMapping(
        id: widget.importId,
        body: MappingRequest(mapping: mapping, mode: _modeFor(job, mapping)),
      ),
    );
  }

  Future<void> _choose(ImportView job, MappingRequestMode mode) async {
    final mapping = _mappingOf(job);
    if (mapping == null || job.mode?.value == mode.value) return;
    await _act(
      _Busy.mode,
      () => _imports.postImportsByIdMapping(
        id: widget.importId,
        body: MappingRequest(mapping: mapping, mode: mode),
      ),
    );
  }

  /// Runs the import, following daily totals as the server makes them.
  /// (Itemising comes back at once and is followed by polling the import.)
  Future<void> _run() async {
    final follower = RequestFollower(
      ref.read(apiProvider).progress,
      onChange: () {
        if (mounted) setState(() {});
      },
    );
    if (_job?.mode == ImportViewMode.dailyTotals) {
      follower.start();
      setState(() => _follower = follower);
    }
    try {
      await _act(
        _Busy.run,
        () => _imports.postImportsByIdRun(
          id: widget.importId,
          progress: follower.token,
        ),
      );
    } finally {
      follower.stop();
      if (mounted) setState(() => _follower = null);
    }
  }

  Future<void> _review(String draftId) async {
    await context.push(AppRoutes.logDraft(draftId));
    if (mounted) await _load();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final job = _job;

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.importTitle),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: [
            if (job != null)
              ..._body(l10n, job)
            else if (_loadError case final error?) ...[
              ErrorMessage(ApiProblem.from(error).message(l10n)),
              Align(
                alignment: AlignmentDirectional.centerStart,
                child: TextButton(onPressed: _load, child: Text(l10n.tryAgain)),
              ),
            ] else
              const Center(child: CircularProgressIndicator()),
          ],
        ),
      ),
    );
  }

  List<Widget> _body(AppLocalizations l10n, ImportView job) {
    final status = job.status;
    final mapping = job.mapping;
    final canMap =
        status == ImportViewStatus.needsMapping ||
        status == ImportViewStatus.mapped ||
        status == ImportViewStatus.failed;
    return [
      ..._top(job),
      const SizedBox(height: TokenSpace.s20),
      if (canMap && mapping == null) ..._unmapped(l10n, job),
      if (canMap && mapping != null) ..._mapped(l10n, job, mapping),
      if (_follower case final follower? when _busy == _Busy.run)
        ..._running(l10n, follower),
      if (_error case final error?) ...[
        const SizedBox(height: TokenSpace.s12),
        ErrorMessage(error),
      ],
      if (status == ImportViewStatus.queued ||
          status == ImportViewStatus.running)
        _Progress(progress: job.progress),
      if (status == ImportViewStatus.ready) ..._ready(l10n, job),
      if (canMap) ..._previewSection(l10n, job),
    ];
  }

  /// The file's header, its notes, why it failed and its gym grids.
  List<Widget> _top(ImportView job) => [
    _Header(job: job),
    for (final note in job.notes ?? const <String>[]) _Note(note),
    if (job.error case final error? when job.status == ImportViewStatus.failed)
      Padding(
        padding: const EdgeInsets.only(top: TokenSpace.s12),
        child: ErrorMessage(error),
      ),
    for (final sheet in job.sheets ?? const <SheetView>[])
      if (sheet.gymGrid == true && (sheet.sessions ?? const []).isNotEmpty)
        Padding(
          padding: const EdgeInsets.only(top: TokenSpace.s16),
          child: GymGridCard(importId: widget.importId, sheet: sheet),
        ),
  ];

  List<Widget> _previewSection(AppLocalizations l10n, ImportView job) => [
    if ((job.headers ?? const []).isNotEmpty) ...[
      const SizedBox(height: TokenSpace.s24),
      SectionLabel(l10n.importPreviewSection),
      const SizedBox(height: TokenSpace.s8),
      _Preview(headers: job.headers!, rows: job.preview ?? const []),
    ],
  ];

  /// No mapping yet: ask Claude for one, or map it yourself.
  List<Widget> _unmapped(AppLocalizations l10n, ImportView job) => [
    Text(
      l10n.importNeedsMapping,
      style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
    ),
    const SizedBox(height: TokenSpace.s12),
    GradientButton(
      label: l10n.importPropose,
      busy: _busy == _Busy.propose,
      onPressed: _busy == null ? _propose : null,
    ),
    Align(
      alignment: AlignmentDirectional.centerStart,
      child: TextButton(
        onPressed: _busy == null ? () => _editMapping(job) : null,
        child: Text(l10n.importMapMyself),
      ),
    ),
  ];

  /// The mapping, the mode and Run.
  List<Widget> _mapped(
    AppLocalizations l10n,
    ImportView job,
    ImportViewMapping mapping,
  ) => [
    SectionLabel(l10n.importMappingSection),
    const SizedBox(height: TokenSpace.s8),
    _MappingSummary(job: job, mapping: mapping),
    Align(
      alignment: AlignmentDirectional.centerStart,
      child: TextButton.icon(
        icon: const Icon(LucideIcons.pencil, size: 18),
        onPressed: _busy == null ? () => _editMapping(job) : null,
        label: Text(l10n.importEditMapping),
      ),
    ),
    const SizedBox(height: TokenSpace.s12),
    SectionLabel(l10n.importModeSection),
    const SizedBox(height: TokenSpace.s4),
    _ModeChoice(
      job: job,
      mapping: mapping,
      cost: _cost(job),
      onChanged: _busy == null ? (mode) => _choose(job, mode) : null,
    ),
    const SizedBox(height: TokenSpace.s12),
    GradientButton(
      label: switch (_cost(job)) {
        final cost? when job.mode == ImportViewMode.itemised =>
          l10n.importRunCosting(cost),
        _ => l10n.importRun,
      },
      busy: _busy == _Busy.run || _busy == _Busy.mode,
      onPressed: _busy == null && job.mode != null ? _run : null,
    ),
  ];

  /// A run's progress while it's followed here.
  List<Widget> _running(AppLocalizations l10n, RequestFollower follower) => [
    const SizedBox(height: TokenSpace.s16),
    GlassCard(
      child: TaskProgress(
        status: requestStatus(
          l10n,
          follower.latest,
          waiting: l10n.progressReadingRows,
          serverSteps: 5,
          elapsed: follower.elapsed,
        ),
      ),
    ),
    const SizedBox(height: TokenSpace.s8),
    Text(
      l10n.progressKeepOpen,
      style: TokenText.caption.copyWith(color: TokenColors.textMuted),
    ),
  ];

  /// A finished run: review its draft, or put back what it saved.
  List<Widget> _ready(AppLocalizations l10n, ImportView job) => [
    Text(
      job.draftId == null ? l10n.importNothingNew : l10n.importReady,
      style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
    ),
    if (job.draftId case final draftId?) ...[
      const SizedBox(height: TokenSpace.s12),
      GradientButton(
        label: l10n.importReview,
        onPressed: () => _review(draftId),
      ),
    ],
    if (_saved.any(
      (changeset) =>
          changeset.revertedAt == null && changeset.createdAt != null,
    )) ...[
      const SizedBox(height: TokenSpace.s20),
      Text(
        l10n.importPutBackHint,
        style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
      ),
      Align(
        alignment: AlignmentDirectional.centerStart,
        child: TextButton.icon(
          icon: const Icon(LucideIcons.rotateCcw, size: 18),
          onPressed: () => _putBack([
            for (final changeset in _saved)
              if (changeset.createdAt != null) changeset,
          ]),
          label: Text(l10n.importPutBack),
        ),
      ),
    ],
  ];

  /// What itemising would cost, in words; null when there's no estimate.
  String? _cost(ImportView job) {
    final cost = job.estimate?.costAud;
    if (cost == null || (job.estimate?.days ?? 0) == 0) return null;
    final l10n = AppLocalizations.of(context);
    return cost < 0.01 ? l10n.importCostUnderACent : _aud.format(cost);
  }
}

/// The mapping as the API sends it back, ready to send again.
ImportMapping? _mappingOf(ImportView job) => switch (job.mapping) {
  final mapping? => ImportMapping.fromJson(mapping.toJson()),
  null => null,
};

/// The mode to send with an edited mapping: the one already chosen while the
/// mapping still allows it, otherwise the one it does allow.
MappingRequestMode _modeFor(ImportView job, ImportMapping mapping) {
  final totals =
      mapping.kcal != null ||
      (mapping.measurements ?? const []).isNotEmpty ||
      (mapping.activities ?? const []).isNotEmpty;
  final notes = mapping.notes != null;
  return switch (job.mode) {
    ImportViewMode.itemised when notes => MappingRequestMode.itemised,
    ImportViewMode.dailyTotals when totals => MappingRequestMode.dailyTotals,
    _ when totals || !notes => MappingRequestMode.dailyTotals,
    _ => MappingRequestMode.itemised,
  };
}

class _Header extends StatelessWidget {
  const _Header({required this.job});

  final ImportView job;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Row(
        children: [
          Icon(
            job.kind == ImportViewKind.text
                ? LucideIcons.fileText
                : LucideIcons.fileSpreadsheet,
          ),
          const SizedBox(width: TokenSpace.s12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(job.fileName ?? '', style: TokenText.title),
                const SizedBox(height: TokenSpace.s4),
                Text(
                  [
                    if (job.sheet case final sheet?
                        when job.kind == ImportViewKind.xlsx)
                      sheet,
                    l10n.importRows(job.rows ?? 0),
                    importStatusLabel(l10n, job.status?.value),
                  ].join(' · '),
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

/// Something to know about the file, such as a gym grid left for Train.
class _Note extends StatelessWidget {
  const _Note(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(top: TokenSpace.s12),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Icon(LucideIcons.info, size: 18, color: TokenColors.textMuted),
          const SizedBox(width: TokenSpace.s10),
          Expanded(
            child: Text(
              text,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ),
        ],
      ),
    );
  }
}

/// Which column feeds which field, and where that came from.
class _MappingSummary extends StatelessWidget {
  const _MappingSummary({required this.job, required this.mapping});

  final ImportView job;
  final ImportViewMapping mapping;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final rows = _rows(l10n);
    final source = _source(l10n);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(source, style: TokenText.bodyS),
          const SizedBox(height: TokenSpace.s12),
          for (final (field, column) in rows)
            Padding(
              padding: const EdgeInsets.only(bottom: TokenSpace.s8),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Expanded(child: Text(field, style: muted)),
                  const SizedBox(width: TokenSpace.s12),
                  Expanded(child: Text(column, style: TokenText.bodyS)),
                ],
              ),
            ),
          if (mapping.provenance case final provenance?)
            Text(importProvenanceLabel(l10n, provenance), style: muted),
        ],
      ),
    );
  }

  /// Each field the mapping fills and the column it reads.
  List<(String, String)> _rows(AppLocalizations l10n) {
    final day = <(String, String?)>[
      (l10n.importFieldKcal, mapping.kcal),
      (l10n.importFieldProtein, mapping.proteinG),
      (l10n.importFieldCarbs, mapping.carbsG),
      (l10n.importFieldFat, mapping.fatG),
      (l10n.importFieldSugar, mapping.sugarG),
      (l10n.importFieldFibre, mapping.fibreG),
      (
        mapping.alcoholAs == ImportMappingAlcoholAs.stdDrinks
            ? l10n.importFieldAlcoholDrinks
            : l10n.importFieldAlcoholMark,
        mapping.alcohol,
      ),
      (l10n.importFieldNotes, mapping.notes),
    ];
    return [
      (
        l10n.importFieldDate,
        [
          mapping.dateColumn,
          if (mapping.dateFormat case final format?) '($format)',
        ].join(' '),
      ),
      for (final (field, column) in day)
        if (column != null) (field, column),
      for (final measurement
          in mapping.measurements ?? const <MeasurementColumn>[])
        (
          [
            measurement.typeKey,
            if (measurement.unit case final unit?) '($unit)',
          ].join(' '),
          measurement.column,
        ),
      for (final activity in mapping.activities ?? const <ActivityColumn>[])
        (l10n.importFieldActivity(activity.type), activity.column),
    ];
  }

  String _source(AppLocalizations l10n) => switch (job.mappingSource) {
    ImportViewMappingSource.detected when job.kind == ImportViewKind.text =>
      l10n.importSourceText,
    ImportViewMappingSource.detected => l10n.importSourceDetected,
    ImportViewMappingSource.ai => l10n.importSourceAi,
    _ => l10n.importSourceUser,
  };
}

/// Daily totals at no cost, or itemised by Claude at the cost shown.
class _ModeChoice extends StatelessWidget {
  const _ModeChoice({
    required this.job,
    required this.mapping,
    required this.cost,
    required this.onChanged,
  });

  final ImportView job;
  final ImportViewMapping mapping;
  final String? cost;
  final ValueChanged<MappingRequestMode>? onChanged;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final totals =
        mapping.kcal != null ||
        (mapping.measurements ?? const []).isNotEmpty ||
        (mapping.activities ?? const []).isNotEmpty;
    final notes = mapping.notes != null;
    final days = job.estimate?.days ?? 0;
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return RadioGroup<String>(
      groupValue: job.mode?.value,
      onChanged: (value) {
        if (value != null) onChanged?.call(MappingRequestMode.fromJson(value));
      },
      child: Column(
        children: [
          RadioListTile<String>(
            value: MappingRequestMode.dailyTotals.value,
            enabled: onChanged != null && totals,
            contentPadding: EdgeInsets.zero,
            title: Text(l10n.importModeTotals),
            subtitle: Text(
              totals ? l10n.importModeTotalsHint : l10n.importModeTotalsNeeds,
              style: muted,
            ),
          ),
          RadioListTile<String>(
            value: MappingRequestMode.itemised.value,
            enabled: onChanged != null && notes,
            contentPadding: EdgeInsets.zero,
            title: Text(l10n.importModeItemised),
            subtitle: Text(switch (cost) {
              _ when !notes => l10n.importModeItemisedNeeds,
              final cost? => l10n.importModeItemisedCost(cost, days),
              null => l10n.importModeItemisedHint,
            }, style: muted),
          ),
        ],
      ),
    );
  }
}

/// How far Claude has got itemising, then the draft being built.
class _Progress extends StatelessWidget {
  const _Progress({required this.progress});

  final Progress? progress;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final total = progress?.daysTotal ?? 0;
    final done = (progress?.daysDone ?? 0).clamp(0, total);
    // Itemising is step 1 of 2; once every day is read, the draft is built.
    final status = switch (total) {
      0 => TaskStatus(label: l10n.importQueued, step: 1, steps: 2),
      _ when done >= total => TaskStatus(
        label: l10n.progressBuildingDraft,
        fraction: 0.5,
        step: 2,
        steps: 2,
      ),
      _ => TaskStatus(
        label: l10n.progressItemising,
        detail: l10n.importProgress(done, total),
        fraction: done / total / 2,
        step: 1,
        steps: 2,
      ),
    };
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        GlassCard(child: TaskProgress(status: status)),
        const SizedBox(height: TokenSpace.s8),
        Text(
          l10n.importCarriesOn,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
      ],
    );
  }
}

/// The sheet's first rows, to check the mapping against.
class _Preview extends StatelessWidget {
  const _Preview({required this.headers, required this.rows});

  static const _shown = 5;

  final List<String> headers;
  final List<List<String>> rows;

  @override
  Widget build(BuildContext context) {
    Widget cell(String text, {bool header = false}) => Padding(
      padding: const EdgeInsets.all(TokenSpace.s8),
      child: Text(
        text,
        maxLines: 2,
        overflow: TextOverflow.ellipsis,
        style: header
            ? TokenText.caption.copyWith(fontWeight: FontWeight.w600)
            : TokenText.caption,
      ),
    );
    return GlassCard(
      padding: EdgeInsets.zero,
      child: SingleChildScrollView(
        scrollDirection: Axis.horizontal,
        child: Table(
          defaultColumnWidth: const FixedColumnWidth(132),
          border: TableBorder(
            horizontalInside: BorderSide(
              color: TokenColors.textMuted.withValues(alpha: 0.2),
            ),
          ),
          children: [
            TableRow(
              children: [for (final name in headers) cell(name, header: true)],
            ),
            for (final row in rows.take(_shown))
              TableRow(
                children: [
                  for (var i = 0; i < headers.length; i++)
                    cell(i < row.length ? row[i] : ''),
                ],
              ),
          ],
        ),
      ),
    );
  }
}

/// How the sheet's numbers were obtained, in words.
String importProvenanceLabel(
  AppLocalizations l10n,
  ImportMappingProvenance provenance,
) => switch (provenance) {
  ImportMappingProvenance.precise => l10n.importProvenancePrecise,
  ImportMappingProvenance.estimated => l10n.importProvenanceEstimated,
  ImportMappingProvenance.reconstructed => l10n.importProvenanceReconstructed,
};
