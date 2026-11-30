import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../../ui/term_help.dart';
import 'body_map.dart';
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
class ReportsScreen extends StatelessWidget {
  const ReportsScreen({super.key, this.exercise});

  /// The exercise to show first: its id, name or an alias, as the coach's
  /// `navigate` gives it (FR-NLI-02). The first exercise if none matches.
  final String? exercise;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return DefaultTabController(
      length: 3,
      child: ScreenBackground(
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
              tabs: [
                Tab(text: l10n.trainByExerciseTab),
                Tab(text: l10n.trainByMuscleTab),
                Tab(text: l10n.trainBySessionTab),
              ],
            ),
          ),
          body: TabBarView(
            children: [
              _ExerciseTab(initial: exercise),
              const _MuscleTab(),
              const _SessionTab(),
            ],
          ),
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

final _muted = TokenText.caption.copyWith(
  fontSize: 12,
  color: TokenColors.textMuted,
);

class _ExerciseTab extends ConsumerStatefulWidget {
  const _ExerciseTab({this.initial});

  final String? initial;

  @override
  ConsumerState<_ExerciseTab> createState() => _ExerciseTabState();
}

class _ExerciseTabState extends ConsumerState<_ExerciseTab> {
  String? _id;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final exercises = ref.watch(_loggedExercisesProvider);
    return _async(
      context,
      exercises,
      () => ref.invalidate(_loggedExercisesProvider),
      (all) {
        if (all.isEmpty) {
          return Center(child: Text(l10n.trainNoHistory, style: _muted));
        }
        final id = _id ?? matching(all, widget.initial)?.id ?? all.first.id!;
        final report = ref.watch(_exerciseReportProvider(id));
        return ListView(
          padding: const EdgeInsets.all(16).clearSystemBar(context),
          children: [
            DropdownButtonFormField<String>(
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
              onChanged: (v) => setState(() => _id = v),
            ),
            const SizedBox(height: 12),
            _async(
              context,
              report,
              () => ref.invalidate(_exerciseReportProvider(id)),
              (r) => _exercise(context, r),
            ),
          ],
        );
      },
    );
  }

  Widget _exercise(BuildContext context, ExerciseReport r) {
    final l10n = AppLocalizations.of(context);
    final history = r.history ?? const <ExerciseSession>[];
    if (history.isEmpty) return Text(l10n.trainNoHistory, style: _muted);
    final records = r.records;
    final date = DateFormat('d MMM');
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _Card(
          label: l10n.trainOverTime,
          children: [
            SizedBox(
              height: 140,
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
            const SizedBox(height: 6),
            Row(
              children: [
                const _Key(color: TokenColors.textPrimary),
                const SizedBox(width: 4),
                TermHelp(
                  term: l10n.trainE1rm,
                  meaning: l10n.termE1rmMeaning,
                  style: _muted,
                ),
                const SizedBox(width: 12),
                const _Key(color: TokenColors.accentLight, dashed: true),
                Text(' ${l10n.trainVolume}', style: _muted),
              ],
            ),
          ],
        ),
        const SizedBox(height: 12),
        _Card(
          label: l10n.trainRecordsLabel,
          children: [
            _Stat(
              l10n.trainHeaviest,
              '${TrainFormat.load(records?.heaviestLoad)} ${l10n.trainKg}',
            ),
            _Stat(
              l10n.trainBestE1rm,
              '${TrainFormat.load(records?.bestE1rm)} ${l10n.trainKg}',
              meaning: l10n.termE1rmMeaning,
            ),
            _Stat(
              l10n.trainBestVolume,
              '${TrainFormat.volume(records?.bestVolume)} ${l10n.trainKg}',
              meaning: l10n.termVolumeMeaning,
            ),
            for (final m
                in (records?.mostRepsAtLoad ?? const <RepsAtLoad>[]).take(4))
              _Stat(
                l10n.trainMostRepsAt(TrainFormat.load(m.load)),
                '${m.reps}',
              ),
            if ((r.stallWeeks ?? 0) > 0)
              _Stat(l10n.trainStalled, l10n.trainWeeksCount(r.stallWeeks!)),
          ],
        ),
        const SizedBox(height: 12),
        _Card(
          label: l10n.trainHistory,
          children: [
            for (final h in history.reversed)
              Padding(
                padding: const EdgeInsets.only(top: 8),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      '${h.occurredOn == null ? '' : date.format(DateTime.parse(h.occurredOn!))} · ${h.sessionName ?? ''}'
                      '${h.weekNo == null ? '' : ' · ${l10n.trainWeekShort(h.weekNo!)}'} · ${TrainFormat.volume(h.volume)} ${l10n.trainKg}',
                      style: TokenText.bodyS.copyWith(
                        fontSize: 13,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                    Text(
                      (h.sets ?? const <GridSet>[])
                          .map((s) => TrainFormat.set(s.loadEntered, s.reps))
                          .join(' · '),
                      style: _muted,
                    ),
                  ],
                ),
              ),
          ],
        ),
      ],
    );
  }
}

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
      padding: const EdgeInsets.all(16).clearSystemBar(context),
      children: [
        Row(
          children: [
            ChoiceChip(
              label: Text(l10n.trainByGroup),
              selected: _by == 'group',
              onSelected: (_) => setState(() => _by = 'group'),
            ),
            const SizedBox(width: 6),
            ChoiceChip(
              label: Text(l10n.trainByMuscle),
              selected: _by == 'muscle',
              onSelected: (_) => setState(() => _by = 'muscle'),
            ),
            const Spacer(),
            DropdownButton<int>(
              value: _weeks,
              items: [
                for (final w in [1, 4, 8, 12])
                  DropdownMenuItem(
                    value: w,
                    child: Text(l10n.trainWeeksCount(w)),
                  ),
              ],
              onChanged: (w) => setState(() => _weeks = w ?? _weeks),
            ),
          ],
        ),
        const SizedBox(height: 12),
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
          return _Card(
            label: l10n.trainBodyMap,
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
        const SizedBox(height: 12),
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
          return _Card(
            label: l10n.trainWeeklyAverage,
            children: [
              if (rows.isEmpty) Text(l10n.trainNoHistory, style: _muted),
              for (final r in rows)
                _Stat(
                  r.name ?? '',
                  l10n.trainSetsAndVolume(
                    TrainFormat.load(r.averageWeeklySets),
                    TrainFormat.volume(r.averageWeeklyVolume),
                  ),
                ),
              const SizedBox(height: 6),
              Text(
                l10n.trainSecondaryNote(
                  TrainFormat.load((m.secondaryWeight ?? 0.5) * 100),
                ),
                style: _muted,
              ),
            ],
          );
        }),
      ],
    );
  }
}

class _SessionTab extends ConsumerWidget {
  const _SessionTab();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return _async(
      context,
      ref.watch(_sessionReportProvider),
      () => ref.invalidate(_sessionReportProvider),
      (r) {
        return ListView(
          padding: const EdgeInsets.all(16).clearSystemBar(context),
          children: [
            _Card(
              label: r.blockName ?? '',
              children: [
                _Stat(
                  l10n.trainSessionsDone,
                  '${r.sessionsDone ?? 0} / ${r.sessionsPlanned ?? 0}',
                ),
                _Stat(
                  l10n.trainBlockVolumeLabel,
                  '${TrainFormat.volume(r.blockVolume)} ${l10n.trainKg}',
                ),
                if (r.previousBlockVolume != null)
                  _Stat(
                    l10n.trainAgainstBlock(r.previousBlockName ?? ''),
                    '${TrainFormat.volume(r.previousBlockVolume)} ${l10n.trainKg} · ${TrainFormat.percent(r.blockPercentChange)}',
                  ),
              ],
            ),
            const SizedBox(height: 12),
            _Card(
              label: l10n.trainSessionsAcrossWeeks,
              children: [
                // Only sessions done at least once.
                for (final s in (r.sessions ?? const <SessionSeries>[]).where(
                  (s) => (s.weeks ?? const <SeriesWeek>[]).any(
                    (w) => (w.volume ?? 0) > 0,
                  ),
                ))
                  _Stat(
                    s.name ?? '',
                    [
                      for (final w in s.weeks ?? const <SeriesWeek>[])
                        w.volume == null
                            ? '–'
                            : '${TrainFormat.volume(w.volume)}${w.percentChange == null ? '' : ' (${TrainFormat.percent(w.percentChange)})'}',
                    ].join(' · '),
                  ),
              ],
            ),
            const SizedBox(height: 12),
            _Card(
              label: l10n.trainStalls,
              children: [
                if ((r.stalls ?? const []).isEmpty)
                  Text(l10n.trainNoStalls(r.stallWeeks ?? 3), style: _muted),
                for (final s in r.stalls ?? const <Stall>[])
                  _Stat(s.name ?? '', l10n.trainWeeksCount(s.weeks ?? 0)),
              ],
            ),
          ],
        );
      },
    );
  }
}

class _Card extends StatelessWidget {
  const _Card({required this.label, required this.children});

  final String label;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.fromLTRB(14, 12, 14, 12),
    decoration: BoxDecoration(
      color: TokenColors.surfaceGlass,
      borderRadius: BorderRadius.circular(TokenRadius.card),
      border: Border.all(color: TokenColors.borderGlass),
    ),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [SectionLabel(label), const SizedBox(height: 6), ...children],
    ),
  );
}

class _Stat extends StatelessWidget {
  const _Stat(this.label, this.value, {this.meaning});

  final String label;
  final String value;

  /// What [label] means, for a term a newcomer may not know (NFR-UX-10).
  final String? meaning;

  @override
  Widget build(BuildContext context) => Padding(
    padding: const EdgeInsets.only(top: 6),
    child: Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Expanded(
          child: Align(
            alignment: Alignment.centerLeft,
            child: meaning == null
                ? Text(label, style: TokenText.bodyS.copyWith(fontSize: 13))
                : TermHelp(
                    term: label,
                    meaning: meaning!,
                    style: TokenText.bodyS.copyWith(fontSize: 13),
                  ),
          ),
        ),
        const SizedBox(width: 8),
        Flexible(
          child: Text(
            value,
            textAlign: TextAlign.right,
            style: TokenText.bodyS.copyWith(
              fontSize: 13,
              fontWeight: FontWeight.w600,
            ),
          ),
        ),
      ],
    ),
  );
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
