import 'dart:math' as math;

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
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../../ui/segmented.dart';
import '../../ui/stat_line.dart';
import '../../ui/term_help.dart';
import 'body_map.dart';
import 'report_widgets.dart';
import 'train_format.dart';

/// The exercises with a history to report: a counted set in a finished
/// session. Others have nothing to show, so they aren't offered.
final _loggedExercisesProvider = FutureProvider.autoDispose<List<ExerciseItem>>(
  (ref) async =>
      (await ref.watch(apiProvider).training.getExercises(logged: true))
          .exercises ??
      const [],
  retry: (_, _) => null,
);

final _exerciseReportProvider = FutureProvider.autoDispose
    .family<ExerciseReport, String>(
      (ref, id) => ref
          .watch(apiProvider)
          .training
          .getTrainingReportsExercisesByExerciseId(exerciseId: id),
      retry: (_, _) => null,
    );

final _muscleReportProvider = FutureProvider.autoDispose
    .family<MuscleReport, (String, int)>(
      (ref, args) => ref
          .watch(apiProvider)
          .training
          .getTrainingReportsMuscles(by: args.$1, weeks: args.$2),
      retry: (_, _) => null,
    );

final _sessionReportProvider = FutureProvider.autoDispose<SessionReport>(
  (ref) =>
      ref.watch(apiProvider).training.getTrainingReportsSessions(stallWeeks: 3),
  retry: (_, _) => null,
);

/// Training reports (FR-TRN-17 to FR-TRN-19): by exercise, by muscle or group
/// with the body map, and by session and block.
class ReportsScreen extends StatefulWidget {
  const ReportsScreen({super.key, this.exercise});

  /// The exercise to show first: its id, name or an alias, as the coach's
  /// `navigate` gives it (FR-NLI-02). The first exercise if none matches.
  final String? exercise;

  @override
  State<ReportsScreen> createState() => _ReportsScreenState();
}

class _ReportsScreenState extends State<ReportsScreen>
    with SingleTickerProviderStateMixin {
  late final _tabs = TabController(length: 3, vsync: this);
  late String? _exercise = widget.exercise;

  @override
  void dispose() {
    _tabs.dispose();
    super.dispose();
  }

  /// Opens the Exercise tab on [id], as a stall's "See history" does.
  void _showExercise(String id) {
    setState(() => _exercise = id);
    _tabs.animateTo(0);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.trainReports),
          bottom: TabBar(
            controller: _tabs,
            tabs: [
              Tab(text: l10n.trainByExerciseTab),
              Tab(text: l10n.trainByMuscleTab),
              Tab(text: l10n.trainBySessionTab),
            ],
          ),
        ),
        body: TabBarView(
          controller: _tabs,
          children: [
            _ExerciseTab(
              wanted: _exercise,
              onChanged: (id) => setState(() => _exercise = id),
            ),
            const _MuscleTab(),
            _SessionTab(onShowExercise: _showExercise),
          ],
        ),
      ),
    );
  }
}

Widget _async<T>(
  BuildContext context,
  AsyncValue<T> value,
  VoidCallback retry,
  Widget Function(T) data,
) {
  final l10n = AppLocalizations.of(context);
  return switch (value) {
    AsyncData(:final value) => data(value),
    AsyncError(:final error) => Padding(
      padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
      child: Column(
        children: [
          ErrorMessage(ApiProblem.from(error).message(l10n)),
          TextButton(onPressed: retry, child: Text(l10n.tryAgain)),
        ],
      ),
    ),
    _ => const Center(child: CircularProgressIndicator()),
  };
}

EdgeInsets _listPadding(BuildContext context) => const EdgeInsets.fromLTRB(
  TokenSpace.s16,
  TokenSpace.s16,
  TokenSpace.s16,
  TokenSpace.s24,
).clearSystemBar(context);

const _gap = SizedBox(height: TokenLayout.cardGap);

final _day = DateFormat('d MMM');

String _date(String? iso) =>
    iso == null ? '' : _day.format(DateTime.parse(iso));

// --- By exercise (FR-TRN-17) ---

class _ExerciseTab extends ConsumerWidget {
  const _ExerciseTab({required this.wanted, required this.onChanged});

  /// The exercise asked for: an id, name or alias.
  final String? wanted;
  final ValueChanged<String> onChanged;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final exercises = ref.watch(_loggedExercisesProvider);
    return _async(
      context,
      exercises,
      () => ref.invalidate(_loggedExercisesProvider),
      (all) {
        if (all.isEmpty) {
          return Center(child: Text(l10n.trainNoHistory, style: reportMuted));
        }
        final id = matching(all, wanted)?.id ?? all.first.id!;
        final report = ref.watch(_exerciseReportProvider(id));
        return ListView(
          padding: _listPadding(context),
          children: [
            DropdownButtonFormField<String>(
              key: ValueKey(id),
              initialValue: id,
              isExpanded: true,
              decoration: InputDecoration(labelText: l10n.trainExercise),
              items: [
                for (final e in all)
                  DropdownMenuItem(
                    value: e.id,
                    child: Text(e.name ?? '', overflow: TextOverflow.ellipsis),
                  ),
              ],
              onChanged: (v) {
                if (v != null) onChanged(v);
              },
            ),
            const SizedBox(height: TokenSpace.s12),
            _async(
              context,
              report,
              () => ref.invalidate(_exerciseReportProvider(id)),
              (r) => _ExerciseReportView(r),
            ),
          ],
        );
      },
    );
  }
}

class _ExerciseReportView extends StatelessWidget {
  const _ExerciseReportView(this.report);

  final ExerciseReport report;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final history = report.history ?? const <ExerciseSession>[];
    if (history.isEmpty) return Text(l10n.trainNoHistory, style: reportMuted);
    final records = report.records;
    final stalled = report.stallWeeks ?? 0;
    final latest = history.last;
    final reps = records?.mostRepsAtLoad ?? const <RepsAtLoad>[];
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        GlassCard(
          hero: true,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Expanded(
                    child: StatLine(
                      label: l10n.trainBestE1rm,
                      value: TrainFormat.load(records?.bestE1rm),
                      unit: l10n.trainKg,
                      onTap: () => showTermHelp(
                        context,
                        term: l10n.trainE1rm,
                        meaning: l10n.termE1rmMeaning,
                      ),
                    ),
                  ),
                  Expanded(
                    child: StatLine(
                      label: l10n.trainHeaviest,
                      value: TrainFormat.load(records?.heaviestLoad),
                      unit: l10n.trainKg,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: TokenSpace.s12),
              StatLine(
                label: l10n.trainBestVolume,
                value: TrainFormat.volume(records?.bestVolume),
                unit: l10n.trainKg,
                onTap: () => showTermHelp(
                  context,
                  term: l10n.trainVolume,
                  meaning: l10n.termVolumeMeaning,
                ),
              ),
              const SizedBox(height: TokenSpace.s14),
              if (stalled > 0)
                StatusPill(
                  icon: LucideIcons.hourglass,
                  text: l10n.trainStalledFor(stalled),
                  colour: TokenColors.statusWarning,
                )
              else
                StatusPill(
                  icon: LucideIcons.trendingUp,
                  text: l10n.trainImproving,
                  colour: TokenColors.accentLight,
                ),
            ],
          ),
        ),
        _gap,
        ReportCard(
          label: l10n.trainOverTime,
          children: [
            SizedBox(
              height: 150,
              child: Semantics(
                label: l10n.trainChartSemantics(history.length),
                child: CustomPaint(
                  painter: _LinesPainter([
                    [for (final h in history) h.bestE1rm?.toDouble()],
                    [for (final h in history) h.volume?.toDouble()],
                  ]),
                ),
              ),
            ),
            const SizedBox(height: TokenSpace.s4),
            Row(
              children: [
                Text(_date(history.first.occurredOn), style: reportMuted),
                const Spacer(),
                if (history.length > 1)
                  Text(_date(latest.occurredOn), style: reportMuted),
              ],
            ),
            const SizedBox(height: TokenSpace.s10),
            Wrap(
              spacing: TokenSpace.s16,
              runSpacing: TokenSpace.s4,
              children: [
                Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    const _Key(color: TokenColors.textPrimary),
                    const SizedBox(width: 6),
                    TermHelp(
                      term: l10n.trainE1rm,
                      meaning: l10n.termE1rmMeaning,
                      style: reportMuted,
                    ),
                    Text(
                      ' ${TrainFormat.load(latest.bestE1rm)} ${l10n.trainKg}',
                      style: reportMuted.copyWith(
                        color: TokenColors.textPrimary,
                      ),
                    ),
                  ],
                ),
                Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    const _Key(color: TokenColors.accentLight, dashed: true),
                    const SizedBox(width: 6),
                    Text(l10n.trainVolume, style: reportMuted),
                    Text(
                      ' ${TrainFormat.volume(latest.volume)} ${l10n.trainKg}',
                      style: reportMuted.copyWith(
                        color: TokenColors.textPrimary,
                      ),
                    ),
                  ],
                ),
              ],
            ),
          ],
        ),
        if (reps.isNotEmpty) ...[
          _gap,
          ReportCard(
            label: l10n.trainMostRepsLabel,
            children: [
              Wrap(
                spacing: TokenSpace.s8,
                runSpacing: TokenSpace.s8,
                children: [
                  for (final m in reps.take(6))
                    _SetPill(
                      TrainFormat.set(m.load, m.reps),
                      note: _date(m.occurredOn),
                    ),
                ],
              ),
            ],
          ),
        ],
        _gap,
        ReportCard(
          label: l10n.trainHistory,
          trailing: l10n.trainKg,
          children: [
            for (final (i, h) in history.reversed.indexed) ...[
              if (i > 0) const ReportDivider(),
              _HistoryRow(
                session: h,
                previous: history.length - 2 - i >= 0
                    ? history[history.length - 2 - i]
                    : null,
              ),
            ],
          ],
        ),
      ],
    );
  }
}

/// One session's work on the exercise: the date, the session and its week,
/// the sets, and the volume with its change on the time before.
class _HistoryRow extends StatelessWidget {
  const _HistoryRow({required this.session, this.previous});

  final ExerciseSession session;
  final ExerciseSession? previous;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final h = session;
    final on = h.occurredOn == null ? null : DateTime.parse(h.occurredOn!);
    final before = previous?.volume;
    final change = before == null || before == 0 || h.volume == null
        ? null
        : (h.volume! - before) / before * 100;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s10),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(
            width: 40,
            child: Column(
              children: [
                Text(
                  on == null ? '' : DateFormat('d').format(on),
                  style: TokenText.title.copyWith(height: 1.1),
                ),
                Text(
                  on == null ? '' : DateFormat('MMM').format(on).toUpperCase(),
                  style: TokenText.label.copyWith(
                    fontSize: 10,
                    color: TokenColors.textMuted,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(width: TokenSpace.s12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  [
                    h.sessionName ?? '',
                    if (h.weekNo != null) l10n.trainWeekShort(h.weekNo!),
                  ].join(' · '),
                  style: reportFigure,
                ),
                const SizedBox(height: 2),
                Text(
                  (h.sets ?? const <HistorySet>[])
                      .map((s) => TrainFormat.set(s.loadEntered, s.reps))
                      .join('  ·  '),
                  style: reportMuted,
                ),
              ],
            ),
          ),
          const SizedBox(width: TokenSpace.s8),
          Column(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              Text(TrainFormat.volume(h.volume), style: reportFigure),
              if (change != null)
                Text(
                  changeText(change),
                  style: reportMuted.copyWith(
                    fontSize: 11,
                    fontWeight: FontWeight.w600,
                    color: changeColour(change),
                  ),
                ),
            ],
          ),
        ],
      ),
    );
  }
}

/// A set as a pill, "98.2 × 8", with a muted note such as its date.
class _SetPill extends StatelessWidget {
  const _SetPill(this.text, {this.note});

  final String text;
  final String? note;

  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
    decoration: BoxDecoration(
      color: TokenColors.surfacePill,
      borderRadius: BorderRadius.circular(TokenRadius.chip),
      border: Border.all(color: TokenColors.borderGlass),
    ),
    child: Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(text, style: reportFigure),
        if (note != null && note!.isNotEmpty)
          Text(note!, style: reportMuted.copyWith(fontSize: 11)),
      ],
    ),
  );
}

// --- By muscle and group (FR-TRN-18) ---

class _MuscleTab extends ConsumerStatefulWidget {
  const _MuscleTab();

  @override
  ConsumerState<_MuscleTab> createState() => _MuscleTabState();
}

class _MuscleTabState extends ConsumerState<_MuscleTab> {
  String _by = 'group';
  int _weeks = 4;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muscles = ref.watch(_muscleReportProvider(('muscle', _weeks)));
    final shown = _by == 'muscle'
        ? muscles
        : ref.watch(_muscleReportProvider(('group', _weeks)));
    return ListView(
      padding: _listPadding(context),
      children: [
        Segmented<String>(
          segments: [
            ('group', l10n.trainByGroup),
            ('muscle', l10n.trainByMuscle),
          ],
          selected: _by,
          onSelected: (v) => setState(() => _by = v),
          semanticLabel: l10n.trainShowBy,
        ),
        const SizedBox(height: TokenSpace.s8),
        Segmented<int>(
          segments: [
            for (final w in [1, 4, 8, 12]) (w, l10n.trainWeeksShort(w)),
          ],
          selected: _weeks,
          onSelected: (w) => setState(() => _weeks = w),
          semanticLabel: l10n.trainPeriod,
        ),
        const SizedBox(height: TokenSpace.s12),
        _async(context, muscles, () => ref.invalidate(_muscleReportProvider), (
          m,
        ) {
          final shades = {
            for (final s in m.bodyMap ?? const <BodyMapShade>[])
              s.muscleKey ?? '': (s.intensity ?? 0).toDouble(),
          };
          final busiest = (m.rows ?? const <MuscleRow>[])
              .where((r) => (r.averageWeeklyVolume ?? 0) > 0)
              .map((r) => r.name)
              .take(3)
              .join(', ');
          return ReportCard(
            label: l10n.trainBodyMap,
            hero: true,
            children: [
              BodyMap(
                intensity: shades,
                semanticsLabel: busiest.isEmpty
                    ? l10n.trainBodyMapEmpty
                    : l10n.trainBodyMapSemantics(busiest),
              ),
            ],
          );
        }),
        _gap,
        _async(context, shown, () => ref.invalidate(_muscleReportProvider), (
          m,
        ) {
          // Only muscles worked in the period.
          final rows =
              (m.rows ?? const <MuscleRow>[])
                  .where(
                    (r) =>
                        (r.averageWeeklySets ?? 0) > 0 ||
                        (r.averageWeeklyVolume ?? 0) > 0,
                  )
                  .toList()
                ..sort(
                  (a, b) => (b.averageWeeklyVolume ?? 0).compareTo(
                    a.averageWeeklyVolume ?? 0,
                  ),
                );
          final top = rows.isEmpty
              ? 0.0
              : (rows.first.averageWeeklyVolume ?? 0).toDouble();
          return ReportCard(
            label: l10n.trainWeeklyAverage,
            note: l10n.trainWeeklyAverageNote,
            children: [
              if (rows.isEmpty) Text(l10n.trainNoHistory, style: reportMuted),
              for (final r in rows)
                Padding(
                  padding: const EdgeInsets.symmetric(vertical: 6),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      Row(
                        children: [
                          Expanded(
                            child: Text(
                              r.name ?? '',
                              style: TokenText.bodyS.copyWith(fontSize: 13),
                            ),
                          ),
                          Text(
                            l10n.trainSetsAndVolume(
                              TrainFormat.load(r.averageWeeklySets),
                              TrainFormat.volume(r.averageWeeklyVolume),
                            ),
                            style: reportFigure,
                          ),
                        ],
                      ),
                      const SizedBox(height: 6),
                      ShareBar(
                        top == 0
                            ? 0
                            : (r.averageWeeklyVolume ?? 0).toDouble() / top,
                        height: 6,
                      ),
                    ],
                  ),
                ),
              const SizedBox(height: TokenSpace.s8),
              Text(
                l10n.trainSecondaryNote(
                  TrainFormat.load((m.secondaryWeight ?? 0.5) * 100),
                ),
                style: reportMuted,
              ),
            ],
          );
        }),
      ],
    );
  }
}

// --- By session and block (FR-TRN-19) ---

class _SessionTab extends ConsumerWidget {
  const _SessionTab({required this.onShowExercise});

  final ValueChanged<String> onShowExercise;

  @override
  Widget build(BuildContext context, WidgetRef ref) => _async(
    context,
    ref.watch(_sessionReportProvider),
    () => ref.invalidate(_sessionReportProvider),
    (r) {
      final all = r.sessions ?? const <SessionSeries>[];
      final weeks = all.fold(0, (n, s) => math.max(n, s.weeks?.length ?? 0));
      // The latest week with anything done: this week, near enough.
      var current = 1;
      for (final s in all) {
        for (final w in s.weeks ?? const <SeriesWeek>[]) {
          if (w.volume != null && (w.week ?? 0) > current) current = w.week!;
        }
      }
      return ListView(
        padding: _listPadding(context),
        children: [
          _BlockCard(report: r, weeks: weeks, current: current),
          _gap,
          _SessionWeeksCard(sessions: all, weeks: weeks, current: current),
          _gap,
          _StallsCard(report: r, onShowExercise: onShowExercise),
        ],
      );
    },
  );
}

/// The block at a glance: its name, the week it's in, sessions done against
/// the plan week by week, and its volume against the last block.
class _BlockCard extends StatelessWidget {
  const _BlockCard({
    required this.report,
    required this.weeks,
    required this.current,
  });

  final SessionReport report;
  final int weeks;
  final int current;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final r = report;
    final done = r.sessionsDone ?? 0;
    final planned = r.sessionsPlanned ?? 0;
    final sessions = r.sessions ?? const <SessionSeries>[];
    final perWeek = weeks == 0 ? 0 : (planned / weeks).round();
    int doneIn(int week) => sessions
        .where(
          (s) => (s.weeks ?? const <SeriesWeek>[]).any(
            (w) => w.week == week && w.volume != null,
          ),
        )
        .length;
    final finished = planned > 0 && done >= planned;
    final previous = r.previousBlockVolume;
    return GlassCard(
      hero: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(child: SectionLabel(l10n.trainThisBlock)),
              if (weeks > 0)
                Text(l10n.trainBlockWeekOf(current, weeks), style: reportMuted),
            ],
          ),
          const SizedBox(height: TokenSpace.s4),
          Text(r.blockName ?? '', style: TokenText.title),
          const SizedBox(height: TokenSpace.s14),
          Row(
            crossAxisAlignment: CrossAxisAlignment.baseline,
            textBaseline: TextBaseline.alphabetic,
            children: [
              Text('$done', style: TokenText.displayL),
              const SizedBox(width: 6),
              Expanded(
                child: Text(
                  l10n.trainOfSessions(planned),
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              ),
              if (planned > 0)
                Text(
                  l10n.trainBlockPercentDone((done * 100 / planned).round()),
                  style: reportFigure.copyWith(color: TokenColors.accentLight),
                ),
            ],
          ),
          const SizedBox(height: TokenSpace.s10),
          if (weeks > 0)
            Semantics(
              label: l10n.trainBlockProgressSemantics(
                done,
                planned,
                current,
                weeks,
              ),
              excludeSemantics: true,
              child: Row(
                children: [
                  for (var w = 1; w <= weeks; w++) ...[
                    if (w > 1) const SizedBox(width: 6),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          ShareBar(
                            perWeek == 0 ? 0 : doneIn(w) / perWeek,
                            height: 10,
                          ),
                          const SizedBox(height: 6),
                          FittedBox(
                            fit: BoxFit.scaleDown,
                            alignment: Alignment.centerLeft,
                            child: Text(
                              l10n.trainWeekSessions(w, doneIn(w), perWeek),
                              style: reportMuted.copyWith(
                                fontSize: 11,
                                color: w == current
                                    ? TokenColors.textPrimary
                                    : TokenColors.textMuted,
                                fontWeight: w == current
                                    ? FontWeight.w600
                                    : FontWeight.w400,
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
                  ],
                ],
              ),
            ),
          const SizedBox(height: TokenSpace.s16),
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: StatLine(
                  label: l10n.trainBlockVolumeLabel,
                  value: TrainFormat.volume(r.blockVolume),
                  unit: l10n.trainKg,
                ),
              ),
              Expanded(
                child: StatLine(
                  label: l10n.trainPerSession,
                  value: done == 0
                      ? '–'
                      : TrainFormat.volume((r.blockVolume ?? 0) / done),
                  unit: l10n.trainKg,
                ),
              ),
            ],
          ),
          if (previous != null && previous > 0) ...[
            const SizedBox(height: TokenSpace.s10),
            // A block under way is short of the whole last block, so it shows
            // how far along it is rather than a fall.
            if (finished && r.blockPercentChange != null)
              DeltaChip(
                r.blockPercentChange!,
                suffix: l10n.trainAgainstBlockShort(r.previousBlockName ?? ''),
              )
            else
              Text(
                l10n.trainBlockSoFar(
                  ((r.blockVolume ?? 0) * 100 / previous).round(),
                  r.previousBlockName ?? '',
                  TrainFormat.volume(previous),
                ),
                style: reportMuted,
              ),
          ],
        ],
      ),
    );
  }
}

/// Each session type down, the block's weeks across: a bar for each week's
/// volume against the session's best week, the volume and its change on the
/// same session the week before.
class _SessionWeeksCard extends StatelessWidget {
  const _SessionWeeksCard({
    required this.sessions,
    required this.weeks,
    required this.current,
  });

  final List<SessionSeries> sessions;
  final int weeks;
  final int current;

  static const _nameWidth = 68.0;
  static const _minColumn = 60.0;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final router = GoRouter.maybeOf(context);
    // Only sessions done at least once.
    final shown = sessions
        .where(
          (s) =>
              (s.weeks ?? const <SeriesWeek>[]).any((w) => (w.volume ?? 0) > 0),
        )
        .toList();
    SeriesWeek? at(SessionSeries s, int week) {
      for (final w in s.weeks ?? const <SeriesWeek>[]) {
        if (w.week == week) return w;
      }
      return null;
    }

    return ReportCard(
      label: l10n.trainSessionsByWeek,
      note: l10n.trainSessionsByWeekNote,
      children: [
        if (shown.isEmpty) Text(l10n.trainNoHistory, style: reportMuted),
        if (shown.isNotEmpty)
          LayoutBuilder(
            builder: (context, box) {
              final column = math.max(
                _minColumn,
                (box.maxWidth - _nameWidth) / math.max(1, weeks),
              );
              Widget weekCells(Widget Function(int week) cell) => Row(
                children: [
                  for (var w = 1; w <= weeks; w++)
                    SizedBox(width: column, child: cell(w)),
                ],
              );
              final header = weekCells(
                (w) => Text(
                  l10n.trainWeekShort(w),
                  textAlign: TextAlign.center,
                  style: reportMuted.copyWith(
                    fontSize: 11,
                    color: w == current
                        ? TokenColors.accentLight
                        : TokenColors.textMuted,
                    fontWeight: w == current
                        ? FontWeight.w600
                        : FontWeight.w400,
                  ),
                ),
              );
              final rows = [
                for (final s in shown)
                  () {
                    final top = (s.weeks ?? const <SeriesWeek>[]).fold<num>(
                      0,
                      (m, w) => math.max(m, w.volume ?? 0),
                    );
                    final latestDone = (s.weeks ?? const <SeriesWeek>[])
                        .where((w) => w.volume != null)
                        .fold<int>(0, (m, w) => math.max(m, w.week ?? 0));
                    return weekCells(
                      (w) => _WeekCell(
                        week: at(s, w),
                        top: top,
                        latest: w == latestDone,
                        state: w < current
                            ? _Pending.missed
                            : w == current
                            ? _Pending.toDo
                            : _Pending.later,
                      ),
                    );
                  }(),
              ];
              final totals = weekCells((w) {
                final sum = shown.fold<num>(
                  0,
                  (t, s) => t + (at(s, w)?.volume ?? 0),
                );
                return Text(
                  w > current || sum == 0 ? '' : TrainFormat.volume(sum),
                  textAlign: TextAlign.center,
                  style: reportFigure.copyWith(fontSize: 12),
                );
              });
              final weeksPart = Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  header,
                  for (final row in rows) ...[
                    const SizedBox(height: TokenSpace.s10),
                    row,
                  ],
                  const SizedBox(height: TokenSpace.s10),
                  totals,
                ],
              );
              final names = Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text('', style: reportMuted.copyWith(fontSize: 11)),
                  for (final s in shown) ...[
                    const SizedBox(height: TokenSpace.s10),
                    SizedBox(
                      height: _WeekCell.height,
                      child: Align(
                        alignment: Alignment.bottomLeft,
                        child: Padding(
                          padding: const EdgeInsets.only(bottom: 16),
                          child: Text(
                            s.name ?? '',
                            maxLines: 2,
                            overflow: TextOverflow.ellipsis,
                            style: reportFigure,
                          ),
                        ),
                      ),
                    ),
                  ],
                  const SizedBox(height: TokenSpace.s10),
                  Text(
                    l10n.trainWeekTotal,
                    style: reportMuted.copyWith(fontWeight: FontWeight.w600),
                  ),
                ],
              );
              final fits = _nameWidth + column * weeks <= box.maxWidth + 0.5;
              return Semantics(
                container: true,
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    SizedBox(width: _nameWidth, child: names),
                    Expanded(
                      child: fits
                          ? weeksPart
                          : SingleChildScrollView(
                              scrollDirection: Axis.horizontal,
                              child: weeksPart,
                            ),
                    ),
                  ],
                ),
              );
            },
          ),
        if (router != null) ...[
          const SizedBox(height: TokenSpace.s8),
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton.icon(
              onPressed: () => router.push(AppRoutes.trainGrid),
              icon: const Icon(LucideIcons.table2, size: 16),
              label: Text(l10n.trainOpenBlockGrid),
            ),
          ),
        ],
      ],
    );
  }
}

/// What an empty week means: missed, still to do this week, or yet to come.
enum _Pending { missed, toDo, later }

/// One session in one week: a bar against the session's best week, then the
/// volume and its change. An empty week before this one says "missed", this
/// week "to do", and later weeks show only the bar's track.
class _WeekCell extends StatelessWidget {
  const _WeekCell({
    required this.week,
    required this.top,
    required this.latest,
    required this.state,
  });

  final SeriesWeek? week;
  final num top;
  final bool latest;
  final _Pending state;

  static const height = 66.0;
  static const _barMax = 30.0;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final volume = week?.volume;
    final change = week?.percentChange;
    final bar = volume == null || top == 0
        ? 3.0
        : 4 + (_barMax - 4) * (volume / top).toDouble();
    final Widget figures;
    if (volume != null) {
      figures = Column(
        children: [
          FittedBox(
            fit: BoxFit.scaleDown,
            child: Text(
              TrainFormat.volume(volume),
              style: reportFigure.copyWith(fontSize: 12),
            ),
          ),
          SizedBox(
            height: 15,
            child: change == null
                ? null
                : FittedBox(
                    fit: BoxFit.scaleDown,
                    child: Text(
                      changeText(change),
                      style: reportMuted.copyWith(
                        fontSize: 10.5,
                        fontWeight: FontWeight.w600,
                        color: changeColour(change),
                      ),
                    ),
                  ),
          ),
        ],
      );
    } else {
      figures = SizedBox(
        height: 31,
        child: state == _Pending.later
            ? null
            : Text(
                state == _Pending.missed
                    ? l10n.trainWeekMissed
                    : l10n.trainWeekToDo,
                style: reportMuted.copyWith(fontSize: 11),
              ),
      );
    }
    return Semantics(
      label: volume == null
          ? l10n.trainWeekNotDone(week?.week ?? 0)
          : l10n.trainWeekVolume(
              week?.week ?? 0,
              TrainFormat.volume(volume),
              change == null ? '' : TrainFormat.percent(change),
            ),
      excludeSemantics: true,
      child: SizedBox(
        height: height,
        child: Column(
          mainAxisAlignment: MainAxisAlignment.end,
          children: [
            Container(
              width: 20,
              height: bar,
              decoration: BoxDecoration(
                color: volume == null
                    ? TokenColors.surfaceTrack
                    : latest
                    ? TokenColors.accentLight
                    : TokenColors.accentLight.withValues(alpha: 0.4),
                borderRadius: const BorderRadius.vertical(
                  top: Radius.circular(4),
                ),
              ),
            ),
            const SizedBox(height: 4),
            figures,
          ],
        ),
      ),
    );
  }
}

/// Exercises with no new best for a while, the longest first: the best and
/// the latest set, the set that would beat the best, and ways on: the
/// exercise's history, or the coach, who knows your progression rules.
class _StallsCard extends StatelessWidget {
  const _StallsCard({required this.report, required this.onShowExercise});

  final SessionReport report;
  final ValueChanged<String> onShowExercise;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final stalls = report.stalls ?? const <Stall>[];
    final threshold = report.stallWeeks ?? 3;
    return ReportCard(
      label: l10n.trainStalls,
      trailing: stalls.isEmpty ? null : '${stalls.length}',
      note: stalls.isEmpty ? null : l10n.trainStallsNote(threshold),
      children: [
        if (stalls.isEmpty)
          Row(
            children: [
              const Icon(
                LucideIcons.circleCheck,
                size: 16,
                color: TokenColors.accentLight,
              ),
              const SizedBox(width: TokenSpace.s8),
              Expanded(
                child: Text(l10n.trainNoStalls(threshold), style: reportMuted),
              ),
            ],
          ),
        for (final (i, s) in stalls.indexed) ...[
          if (i > 0) const SizedBox(height: TokenSpace.s10),
          _StallTile(stall: s, onShowExercise: onShowExercise),
        ],
      ],
    );
  }
}

class _StallTile extends StatelessWidget {
  const _StallTile({required this.stall, required this.onShowExercise});

  final Stall stall;
  final ValueChanged<String> onShowExercise;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final s = stall;
    final best = s.best;
    final latest = s.latest;
    final target = s.target;
    final router = GoRouter.maybeOf(context);
    Widget fact(String label, num? load, int? reps, num? e1rm, String? on) =>
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(label, style: reportMuted.copyWith(fontSize: 11)),
              const SizedBox(height: 2),
              Text(
                l10n.trainStallTargetSet(TrainFormat.load(load), reps ?? 0),
                style: reportFigure,
              ),
              Text(
                l10n.trainStallSetDetail(TrainFormat.volume(e1rm), _date(on)),
                style: reportMuted.copyWith(fontSize: 11),
              ),
            ],
          ),
        );
    return Container(
      padding: const EdgeInsets.fromLTRB(14, 12, 14, 4),
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        border: Border.all(color: TokenColors.borderGlass),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: Text(
                  s.name ?? '',
                  style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
                ),
              ),
              const SizedBox(width: TokenSpace.s8),
              StatusPill(
                icon: LucideIcons.hourglass,
                text: l10n.trainStallWeeks(s.weeks ?? 0),
                colour: TokenColors.statusWarning,
              ),
            ],
          ),
          if (best != null || latest != null) ...[
            const SizedBox(height: TokenSpace.s10),
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                if (best != null)
                  fact(
                    l10n.trainStallBest,
                    best.loadEntered,
                    best.reps,
                    best.e1rm,
                    best.occurredOn,
                  ),
                if (latest != null)
                  fact(
                    l10n.trainStallLatest,
                    latest.loadEntered,
                    latest.reps,
                    latest.e1rm,
                    latest.occurredOn,
                  ),
              ],
            ),
          ],
          if (target != null) ...[
            const SizedBox(height: TokenSpace.s10),
            Row(
              children: [
                const Icon(
                  LucideIcons.target,
                  size: 14,
                  color: TokenColors.textTarget,
                ),
                const SizedBox(width: 6),
                Expanded(
                  child: Text.rich(
                    TextSpan(
                      text: l10n.trainStallTarget,
                      style: reportMuted,
                      children: [
                        TextSpan(
                          text: l10n.trainStallTargetSet(
                            TrainFormat.load(target.loadEntered),
                            target.reps ?? 0,
                          ),
                          style: reportFigure.copyWith(
                            color: TokenColors.textTarget,
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
              ],
            ),
          ],
          const SizedBox(height: TokenSpace.s4),
          Wrap(
            spacing: TokenSpace.s4,
            children: [
              if (s.exerciseId != null)
                TextButton.icon(
                  onPressed: () => onShowExercise(s.exerciseId!),
                  icon: const Icon(LucideIcons.history, size: 16),
                  label: Text(l10n.trainSeeHistory),
                ),
              if (router != null)
                TextButton.icon(
                  onPressed: () => router.push(
                    AppRoutes.coachAsk(
                      l10n.trainStallQuestion(
                        s.name ?? '',
                        s.weeks ?? 0,
                        best == null
                            ? '–'
                            : l10n.trainStallTargetSet(
                                TrainFormat.load(best.loadEntered),
                                best.reps ?? 0,
                              ),
                        latest == null
                            ? '–'
                            : l10n.trainStallTargetSet(
                                TrainFormat.load(latest.loadEntered),
                                latest.reps ?? 0,
                              ),
                      ),
                    ),
                  ),
                  icon: const Icon(LucideIcons.sparkles, size: 16),
                  label: Text(l10n.trainAskCoach),
                ),
            ],
          ),
        ],
      ),
    );
  }
}

class _Key extends StatelessWidget {
  const _Key({required this.color, this.dashed = false});

  final Color color;
  final bool dashed;

  @override
  Widget build(BuildContext context) => SizedBox(
    width: 18,
    height: 3,
    child: dashed
        ? Row(
            children: [
              for (var i = 0; i < 3; i++)
                Expanded(
                  child: Container(
                    margin: const EdgeInsets.only(right: 2),
                    color: color,
                  ),
                ),
            ],
          )
        : ColoredBox(color: color),
  );
}

/// Two series over the sessions, each scaled to its own range: e1RM solid,
/// volume dashed (DESIGN.md §1: lines differ by dash, not just colour).
class _LinesPainter extends CustomPainter {
  _LinesPainter(this.series);

  final List<List<double?>> series;

  @override
  void paint(Canvas canvas, Size size) {
    final grid = Paint()..color = TokenColors.chartGrid;
    for (var i = 0; i <= 3; i++) {
      canvas.drawLine(
        Offset(0, size.height * i / 3),
        Offset(size.width, size.height * i / 3),
        grid,
      );
    }
    for (final (index, values) in series.indexed) {
      final known = values.whereType<double>();
      if (known.isEmpty) continue;
      final lo = known.reduce((a, b) => a < b ? a : b);
      final hi = known.reduce((a, b) => a > b ? a : b);
      final span = hi - lo == 0 ? 1 : hi - lo;
      final points = <Offset>[
        for (final (i, v) in values.indexed)
          if (v != null)
            Offset(
              values.length == 1
                  ? size.width / 2
                  : size.width * i / (values.length - 1),
              size.height - 6 - (size.height - 12) * (v - lo) / span,
            ),
      ];
      final paint = Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = index == 0 ? 2.5 : 2
        ..color = index == 0
            ? TokenColors.textPrimary
            : TokenColors.accentLight;
      for (var i = 1; i < points.length; i++) {
        if (index == 1) {
          _dashed(canvas, points[i - 1], points[i], paint);
        } else {
          canvas.drawLine(points[i - 1], points[i], paint);
        }
      }
      for (final p in points) {
        canvas.drawCircle(p, 2.5, paint..style = PaintingStyle.fill);
        paint.style = PaintingStyle.stroke;
      }
    }
  }

  static void _dashed(Canvas canvas, Offset a, Offset b, Paint paint) {
    final length = (b - a).distance;
    final direction = (b - a) / length;
    for (var d = 0.0; d < length; d += 10) {
      canvas.drawLine(
        a + direction * d,
        a + direction * (d + 6 > length ? length : d + 6),
        paint,
      );
    }
  }

  @override
  bool shouldRepaint(_LinesPainter old) => old.series != series;
}

/// The exercise [wanted] names: by id, or by name or alias in any case.
@visibleForTesting
ExerciseItem? matching(List<ExerciseItem> all, String? wanted) {
  final key = wanted?.trim().toLowerCase();
  if (key == null || key.isEmpty) return null;
  for (final exercise in all) {
    if (exercise.id == wanted) return exercise;
  }
  for (final exercise in all) {
    if (exercise.name?.toLowerCase() == key ||
        (exercise.aliases ?? const []).any((a) => a.toLowerCase() == key)) {
      return exercise;
    }
  }
  return null;
}
