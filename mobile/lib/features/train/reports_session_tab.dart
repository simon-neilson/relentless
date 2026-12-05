part of 'reports_screen.dart';

// The Sessions tab's cards: the block, the weeks table and its cells.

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
