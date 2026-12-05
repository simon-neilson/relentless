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
import 'body_map.dart';
import 'report_widgets.dart';
import 'set_edit_sheet.dart';
import 'train_format.dart';
import 'weight_units.dart';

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

/// Training reports (FR-TRN-18, FR-TRN-19): by muscle or group with the
/// body map, and by session and block. An exercise's history is its own page
/// (FR-TRN-47).
class ReportsScreen extends StatefulWidget {
  const ReportsScreen({super.key});

  @override
  State<ReportsScreen> createState() => _ReportsScreenState();
}

class _ReportsScreenState extends State<ReportsScreen>
    with SingleTickerProviderStateMixin {
  late final _tabs = TabController(length: 2, vsync: this);

  @override
  void dispose() {
    _tabs.dispose();
    super.dispose();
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
              Tab(text: l10n.trainByMuscleTab),
              Tab(text: l10n.trainBySessionTab),
            ],
          ),
        ),
        body: TabBarView(
          controller: _tabs,
          children: [
            const _MuscleTab(),
            _SessionTab(
              onShowExercise: (id) => context.push(AppRoutes.trainExercise(id)),
            ),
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
        _async(
          context,
          muscles,
          () => ref.invalidate(_muscleReportProvider),
          (m) => _bodyMap(l10n, m),
        ),
        _gap,
        _async(
          context,
          shown,
          () => ref.invalidate(_muscleReportProvider),
          (m) => _weeklyAverage(l10n, m),
        ),
      ],
    );
  }

  /// The body map, shaded by how much each muscle was worked.
  Widget _bodyMap(AppLocalizations l10n, MuscleReport m) {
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
  }

  /// Sets and volume a week for each muscle worked in the period, busiest
  /// first.
  Widget _weeklyAverage(AppLocalizations l10n, MuscleReport m) {
    final unit = ref.watch(gymWeightUnitProvider);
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
      note: l10n.trainWeeklyAverageNote(unit.symbol(l10n)),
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
                        WeightFormat.volume(r.averageWeeklyVolume, unit),
                        unit.symbol(l10n),
                      ),
                      style: reportFigure,
                    ),
                  ],
                ),
                const SizedBox(height: 6),
                ShareBar(
                  top == 0 ? 0 : (r.averageWeeklyVolume ?? 0).toDouble() / top,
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
class _BlockCard extends ConsumerWidget {
  const _BlockCard({
    required this.report,
    required this.weeks,
    required this.current,
  });

  final SessionReport report;
  final int weeks;
  final int current;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // Volumes show in the gym-weights default (FR-TRN-49).
    final unit = ref.watch(gymWeightUnitProvider);
    final r = report;
    final done = r.sessionsDone ?? 0;
    final planned = r.sessionsPlanned ?? 0;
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
          if (weeks > 0) _weekBars(l10n, done, planned),
          const SizedBox(height: TokenSpace.s16),
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: StatLine(
                  label: l10n.trainBlockVolumeLabel,
                  value: WeightFormat.volume(r.blockVolume, unit),
                  unit: unit.symbol(l10n),
                ),
              ),
              Expanded(
                child: StatLine(
                  label: l10n.trainPerSession,
                  value: done == 0
                      ? '–'
                      : WeightFormat.volume((r.blockVolume ?? 0) / done, unit),
                  unit: unit.symbol(l10n),
                ),
              ),
            ],
          ),
          if (previous != null && previous > 0) ...[
            const SizedBox(height: TokenSpace.s10),
            _againstLast(
              l10n,
              unit,
              previous,
              finished: planned > 0 && done >= planned,
            ),
          ],
        ],
      ),
    );
  }

  /// Sessions done against the plan, week by week.
  Widget _weekBars(AppLocalizations l10n, int done, int planned) {
    final sessions = report.sessions ?? const <SessionSeries>[];
    final perWeek = weeks == 0 ? 0 : (planned / weeks).round();
    int doneIn(int week) => sessions
        .where(
          (s) => (s.weeks ?? const <SeriesWeek>[]).any(
            (w) => w.week == week && w.volume != null,
          ),
        )
        .length;
    return Semantics(
      label: l10n.trainBlockProgressSemantics(done, planned, current, weeks),
      excludeSemantics: true,
      child: Row(
        children: [
          for (var w = 1; w <= weeks; w++) ...[
            if (w > 1) const SizedBox(width: 6),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  ShareBar(perWeek == 0 ? 0 : doneIn(w) / perWeek, height: 10),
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
    );
  }

  /// The block's volume against the last block. A block under way is short
  /// of the whole last block, so it shows how far along it is rather than a
  /// fall.
  Widget _againstLast(
    AppLocalizations l10n,
    WeightUnit unit,
    num previous, {
    required bool finished,
  }) {
    final r = report;
    if (finished && r.blockPercentChange != null) {
      return DeltaChip(
        r.blockPercentChange!,
        suffix: l10n.trainAgainstBlockShort(r.previousBlockName ?? ''),
      );
    }
    return Text(
      l10n.trainBlockSoFar(
        ((r.blockVolume ?? 0) * 100 / previous).round(),
        r.previousBlockName ?? '',
        WeightFormat.volume(previous, unit),
        unit.symbol(l10n),
      ),
      style: reportMuted,
    );
  }
}

/// Each session type down, the block's weeks across: a bar for each week's
/// volume against the session's best week, the volume and its change on the
/// same session the week before.
class _SessionWeeksCard extends ConsumerWidget {
  const _SessionWeeksCard({
    required this.sessions,
    required this.weeks,
    required this.current,
  });

  final List<SessionSeries> sessions;
  final int weeks;
  final int current;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // Volumes show in the gym-weights default (FR-TRN-49).
    final unit = ref.watch(gymWeightUnitProvider);
    final router = GoRouter.maybeOf(context);
    // Only sessions done at least once.
    final shown = sessions
        .where(
          (s) =>
              (s.weeks ?? const <SeriesWeek>[]).any((w) => (w.volume ?? 0) > 0),
        )
        .toList();
    return ReportCard(
      label: l10n.trainSessionsByWeek,
      note: l10n.trainSessionsByWeekNote(unit.symbol(l10n)),
      children: [
        if (shown.isEmpty) Text(l10n.trainNoHistory, style: reportMuted),
        if (shown.isNotEmpty)
          LayoutBuilder(
            builder: (context, box) => _WeeksTable(
              shown: shown,
              weeks: weeks,
              current: current,
              unit: unit,
              width: box.maxWidth,
            ),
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

/// The sessions by week as a table: names down the side, then a column a
/// week, scrolling sideways when the weeks don't fit.
class _WeeksTable extends StatelessWidget {
  const _WeeksTable({
    required this.shown,
    required this.weeks,
    required this.current,
    required this.unit,
    required this.width,
  });

  final List<SessionSeries> shown;
  final int weeks;
  final int current;
  final WeightUnit unit;
  final double width;

  static const _nameWidth = 68.0;
  static const _minColumn = 60.0;

  double get _column =>
      math.max(_minColumn, (width - _nameWidth) / math.max(1, weeks));

  static SeriesWeek? _at(SessionSeries s, int week) {
    for (final w in s.weeks ?? const <SeriesWeek>[]) {
      if (w.week == week) return w;
    }
    return null;
  }

  Widget _weekCells(Widget Function(int week) cell) => Row(
    children: [
      for (var w = 1; w <= weeks; w++) SizedBox(width: _column, child: cell(w)),
    ],
  );

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final weeksPart = Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        _header(l10n),
        for (final s in shown) ...[
          const SizedBox(height: TokenSpace.s10),
          _sessionRow(s),
        ],
        const SizedBox(height: TokenSpace.s10),
        _totals(),
      ],
    );
    final fits = _nameWidth + _column * weeks <= width + 0.5;
    return Semantics(
      container: true,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(width: _nameWidth, child: _names(l10n)),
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
  }

  Widget _header(AppLocalizations l10n) => _weekCells(
    (w) => Text(
      l10n.trainWeekShort(w),
      textAlign: TextAlign.center,
      style: reportMuted.copyWith(
        fontSize: 11,
        color: w == current ? TokenColors.accentLight : TokenColors.textMuted,
        fontWeight: w == current ? FontWeight.w600 : FontWeight.w400,
      ),
    ),
  );

  /// A session's weeks, each against its best week.
  Widget _sessionRow(SessionSeries s) {
    final top = (s.weeks ?? const <SeriesWeek>[]).fold<num>(
      0,
      (m, w) => math.max(m, w.volume ?? 0),
    );
    final latestDone = (s.weeks ?? const <SeriesWeek>[])
        .where((w) => w.volume != null)
        .fold<int>(0, (m, w) => math.max(m, w.week ?? 0));
    return _weekCells(
      (w) => _WeekCell(
        week: _at(s, w),
        top: top,
        latest: w == latestDone,
        state: w < current
            ? _Pending.missed
            : w == current
            ? _Pending.toDo
            : _Pending.later,
      ),
    );
  }

  /// Each week's volume over every session, up to this week.
  Widget _totals() => _weekCells((w) {
    final sum = shown.fold<num>(0, (t, s) => t + (_at(s, w)?.volume ?? 0));
    return Text(
      w > current || sum == 0 ? '' : WeightFormat.volume(sum, unit),
      textAlign: TextAlign.center,
      style: reportFigure.copyWith(fontSize: 12),
    );
  });

  Widget _names(AppLocalizations l10n) => Column(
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
}

/// What an empty week means: missed, still to do this week, or yet to come.
enum _Pending { missed, toDo, later }

/// One session in one week: a bar against the session's best week, then the
/// volume and its change. An empty week before this one says "missed", this
/// week "to do", and later weeks show only the bar's track.
class _WeekCell extends ConsumerWidget {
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
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // Volumes show in the gym-weights default (FR-TRN-49).
    final unit = ref.watch(gymWeightUnitProvider);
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
              WeightFormat.volume(volume, unit),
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
              WeightFormat.volume(volume, unit),
              change == null ? '' : TrainFormat.percent(change),
              unit.symbol(l10n),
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

class _StallTile extends ConsumerWidget {
  const _StallTile({required this.stall, required this.onShowExercise});

  final Stall stall;
  final ValueChanged<String> onShowExercise;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final s = stall;
    final best = s.best;
    final latest = s.latest;
    final target = s.target;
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
                  _StallFact(
                    label: l10n.trainStallBest,
                    set: best.toJson(),
                    reps: best.reps,
                    e1rm: best.e1rm,
                    on: best.occurredOn,
                    setId: best.setId,
                    workoutId: best.workoutId,
                  ),
                if (latest != null)
                  _StallFact(
                    label: l10n.trainStallLatest,
                    set: latest.toJson(),
                    reps: latest.reps,
                    e1rm: latest.e1rm,
                    on: latest.occurredOn,
                    setId: latest.setId,
                    workoutId: latest.workoutId,
                  ),
              ],
            ),
          ],
          if (target != null) ...[
            const SizedBox(height: TokenSpace.s10),
            _target(l10n, target),
          ],
          const SizedBox(height: TokenSpace.s4),
          _actions(context, l10n),
        ],
      ),
    );
  }

  /// A set to aim for.
  Widget _target(AppLocalizations l10n, StallTarget2 target) => Row(
    children: [
      const Icon(LucideIcons.target, size: 14, color: TokenColors.textTarget),
      const SizedBox(width: 6),
      Expanded(
        child: Text.rich(
          TextSpan(
            text: l10n.trainStallTarget,
            style: reportMuted,
            children: [
              TextSpan(
                text: _typedSet(l10n, target.toJson(), target.reps),
                style: reportFigure.copyWith(color: TokenColors.textTarget),
              ),
            ],
          ),
        ),
      ),
    ],
  );

  /// See the exercise's history, and ask the coach what to try.
  Widget _actions(BuildContext context, AppLocalizations l10n) {
    final s = stall;
    final best = s.best;
    final latest = s.latest;
    final router = GoRouter.maybeOf(context);
    return Wrap(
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
                      : _typedSet(l10n, best.toJson(), best.reps),
                  latest == null
                      ? '–'
                      : _typedSet(l10n, latest.toJson(), latest.reps),
                ),
              ),
            ),
            icon: const Icon(LucideIcons.sparkles, size: 16),
            label: Text(l10n.trainAskCoach),
          ),
      ],
    );
  }
}

/// A set shows as typed, in its own unit (FR-TRN-49).
String _typedSet(AppLocalizations l10n, Map<String, Object?> set, int? reps) {
  final typed = typedOf(set);
  return l10n.trainStallTargetSet(
    TrainFormat.load(typed.amount),
    reps ?? 0,
    typed.unit.symbol(l10n),
  );
}

/// A stall's best or latest set, which opens its editor (FR-TRN-48).
class _StallFact extends ConsumerWidget {
  const _StallFact({
    required this.label,
    required this.set,
    required this.reps,
    required this.e1rm,
    required this.on,
    required this.setId,
    required this.workoutId,
  });

  final String label;
  final Map<String, Object?> set;
  final int? reps;
  final num? e1rm;
  final String? on;
  final String? setId;
  final String? workoutId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final setId = this.setId;
    final workoutId = this.workoutId;
    return Expanded(
      child: InkWell(
        borderRadius: BorderRadius.circular(TokenRadius.chip),
        // Every set shown opens its editor (FR-TRN-48).
        onTap: setId == null || workoutId == null
            ? null
            : () async {
                final changed = await openSetEditor(
                  context,
                  ref,
                  workoutId: workoutId,
                  setId: setId,
                  onOpenSession: () =>
                      context.push(AppRoutes.trainSessionView(workoutId)),
                );
                if (changed) ref.invalidate(_sessionReportProvider);
              },
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(label, style: reportMuted.copyWith(fontSize: 11)),
            const SizedBox(height: 2),
            Text(_typedSet(l10n, set, reps), style: reportFigure),
            Text(
              l10n.trainStallSetDetail(
                WeightFormat.volume(e1rm, typedOf(set).unit),
                _date(on),
                typedOf(set).unit.symbol(l10n),
              ),
              style: reportMuted.copyWith(fontSize: 11),
            ),
          ],
        ),
      ),
    );
  }
}
