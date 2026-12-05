part of 'person_screen.dart';

// A shared person: the pages a session, an exercise and the plan open, and the
// figures on them.

/// One session's summary, with every set (FR-SHR-06). Sets aren't buttons.
class PersonSessionScreen extends ConsumerWidget {
  const PersonSessionScreen({
    super.key,
    required this.shareId,
    required this.sessionId,
  });

  final String shareId;
  final String sessionId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final detail = ref.watch(_session((shareId, sessionId)));
    return _DetailPage(
      title: detail.value?.session?.name ?? '',
      children: _loading(detail, l10n, (d) {
        if (d.session == null) return const [];
        return [
          _summaryCard(l10n, d),
          for (final e in d.exercises ?? const <PersonSessionExercise>[])
            _exerciseCard(context, l10n, e),
        ];
      }),
    );
  }

  static Widget _summaryCard(AppLocalizations l10n, PersonSession d) {
    final s = d.session!;
    final minutes = s.startedAt != null && s.endedAt != null
        ? s.endedAt!.difference(s.startedAt!).inMinutes
        : null;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            [
              _dayOf(s.day),
              ?s.type,
              if (s.weekNo case final week?) l10n.peopleWeekNo(week),
              if (minutes != null) l10n.peopleMinutes(minutes),
            ].join(' · '),
            style: _muted,
          ),
          const SizedBox(height: TokenSpace.s8),
          Text(
            '${_weight(l10n, WeightFormat.volume(s.volume, _unit(d.weightUnit)), _unit(d.weightUnit))}  '
            '${TrainFormat.percent(d.percentChange)}',
            style: TokenText.title,
          ),
          if (s.bodyweightLeftOut == true)
            Text(l10n.peopleVolumeLeftOut, style: _muted),
          if (d.headline case final h?)
            Text('${h.name}: ${TrainFormat.load(h.value)} ${h.unit ?? ''}'),
        ],
      ),
    );
  }

  Widget _exerciseCard(
    BuildContext context,
    AppLocalizations l10n,
    PersonSessionExercise e,
  ) => GlassCard(
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        InkWell(
          onTap: () =>
              context.push(AppRoutes.personExercise(shareId, e.exerciseId!)),
          child: Text(e.name ?? '', style: TokenText.title),
        ),
        const SizedBox(height: TokenSpace.s8),
        for (final set in e.sets ?? const <PersonSet>[]) _setRow(l10n, e, set),
        const SizedBox(height: TokenSpace.s4),
        Text(
          e.bodyweightLeftOut == true
              ? l10n.peopleExerciseLeftOut
              : _weight(
                  l10n,
                  WeightFormat.volume(e.volume, _unit(e.weightUnit)),
                  _unit(e.weightUnit),
                ),
          style: _muted,
        ),
      ],
    ),
  );

  static Widget _setRow(
    AppLocalizations l10n,
    PersonSessionExercise e,
    PersonSet set,
  ) => Padding(
    padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
    child: Row(
      children: [
        SizedBox(
          width: 72,
          child: Text(
            [
              '${set.setNo ?? ''}',
              if (set.kind case final kind? when kind != PersonSetKind.working)
                kind == PersonSetKind.warmup
                    ? l10n.peopleWarmup
                    : l10n.peopleDrop,
            ].join(' · '),
            style: _muted,
          ),
        ),
        Expanded(
          child: Text(
            setFigures(
              l10n,
              [
                for (final m
                    in e.measures ??
                        const <PersonSessionExerciseMeasuresItem>[])
                  m.value,
              ],
              set,
              e.unit,
            ),
          ),
        ),
      ],
    ),
  );
}

/// A set's figures, by what the exercise records: "60 kg × 8", "8 reps",
/// "1:30", "400 m". A weight shows as typed, in the unit it was typed in
/// (FR-TRN-49).
String setFigures(
  AppLocalizations l10n,
  List<String> measures,
  PersonSet set,
  String? unit,
) {
  final parts = _weightAndReps(l10n, measures, set);
  if (measures.contains('TIME') && set.durationSeconds != null) {
    parts.add(TrainFormat.clock(Duration(seconds: set.durationSeconds!)));
  }
  if (measures.contains('DISTANCE')) {
    parts.add(TrainFormat.distance(set.distanceMeters));
  }
  if (measures.contains('COUNT') && set.count != null) {
    parts.add('${set.count}');
  }
  if (measures.contains('NUMBER') && set.value != null) {
    parts.add('${StatsFormat.tidy(set.value)} ${unit ?? ''}'.trim());
  }
  return parts.isEmpty ? '–' : parts.join(' · ');
}

/// The weight and reps part of [setFigures]: "60 kg × 8", "60 kg" or
/// "8 reps".
List<String> _weightAndReps(
  AppLocalizations l10n,
  List<String> measures,
  PersonSet set,
) {
  final amount = set.enteredAmount ?? set.loadEntered;
  final typedIn = _unit(set.enteredUnit).symbol(l10n);
  if (measures.contains('WEIGHT') && measures.contains('REPS')) {
    return [TrainFormat.set(amount, set.reps, unit: typedIn)];
  }
  return [
    if (measures.contains('WEIGHT') && amount != null)
      '${TrainFormat.load(amount)} $typedIn',
    if (measures.contains('REPS')) l10n.peopleReps(set.reps ?? 0),
  ];
}

// ---- Exercises --------------------------------------------------------------

/// One exercise's page (FR-TRN-47), read-only: records and history.
class PersonExerciseScreen extends ConsumerWidget {
  const PersonExerciseScreen({
    super.key,
    required this.shareId,
    required this.exerciseId,
  });

  final String shareId;
  final String exerciseId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final exercise = ref.watch(_exercise((shareId, exerciseId)));
    return _DetailPage(
      title: exercise.value?.name ?? '',
      children: _loading(exercise, l10n, (e) {
        final r = e.records;
        final unit = _unit(e.weightUnit);
        final measures = [
          for (final m in e.measures ?? const <PersonExerciseMeasuresItem>[])
            m.value,
        ];
        return [
          GlassCard(
            child: e.bodyweightLeftOut == true
                ? Text(l10n.peopleExercisePrivate, style: _muted)
                : Column(
                    children: [
                      _Figure(
                        l10n.peopleRecordHeaviest,
                        _weight(
                          l10n,
                          WeightFormat.load(r?.heaviestLoad, unit),
                          unit,
                        ),
                      ),
                      _Figure(
                        l10n.peopleRecordE1rm,
                        _weight(
                          l10n,
                          WeightFormat.load(r?.bestE1rm, unit),
                          unit,
                        ),
                      ),
                      _Figure(
                        l10n.peopleRecordVolume,
                        _weight(
                          l10n,
                          WeightFormat.volume(r?.bestVolume, unit),
                          unit,
                        ),
                      ),
                    ],
                  ),
          ),
          for (final h
              in (e.history ?? const <PersonExerciseSession>[]).reversed)
            GlassCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  InkWell(
                    onTap: () => context.push(
                      AppRoutes.personSession(shareId, h.sessionId!),
                    ),
                    child: Text(
                      '${_dayOf(h.day)} · ${h.sessionName ?? ''}',
                      style: TokenText.body,
                    ),
                  ),
                  const SizedBox(height: TokenSpace.s4),
                  Text(
                    [
                      for (final s in h.sets ?? const <PersonSet>[])
                        setFigures(l10n, measures, s, null),
                    ].join(', '),
                    style: _muted,
                  ),
                ],
              ),
            ),
        ];
      }),
    );
  }
}

class _Figure extends StatelessWidget {
  const _Figure(this.label, this.value);

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) => Padding(
    padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
    child: Row(
      children: [
        Expanded(child: Text(label, style: _muted)),
        Text(value),
      ],
    ),
  );
}

// ---- Plan -------------------------------------------------------------------

class _PlanTab extends ConsumerWidget {
  const _PlanTab({required this.shareId});

  final String shareId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return _TabList(
      children: _loading(ref.watch(_plan(shareId)), l10n, (p) {
        if (p == null) return [Text(l10n.peopleNoPlan, style: _muted)];
        final weeks = [for (var w = 1; w <= (p.weeks ?? 0); w++) w];
        final unit = _unit(p.weightUnit);
        return [
          Text(p.name ?? '', style: TokenText.title),
          Text(
            [
              l10n.peopleBlockDone(p.sessionsDone ?? 0, p.sessionsPlanned ?? 0),
              _weight(l10n, WeightFormat.volume(p.blockVolume, unit), unit),
              if (p.bodyweightLeftOut == true) l10n.peopleLeftOut,
            ].join(' · '),
            style: _muted,
          ),
          GlassCard(
            padding: const EdgeInsets.all(TokenSpace.s8),
            child: SingleChildScrollView(
              scrollDirection: Axis.horizontal,
              child: DataTable(
                columnSpacing: TokenSpace.s16,
                columns: [
                  DataColumn(label: Text(l10n.peopleSession)),
                  for (final w in weeks)
                    DataColumn(
                      numeric: true,
                      label: Text(l10n.peopleWeekNo(w)),
                    ),
                ],
                rows: [
                  for (final s in p.sessions ?? const <PersonPlanSession>[])
                    DataRow(
                      cells: [
                        DataCell(Text(s.name ?? '')),
                        for (final w in weeks)
                          DataCell(
                            _cell(
                              context,
                              l10n,
                              s.cells?.where((c) => c.week == w).firstOrNull,
                              unit,
                            ),
                          ),
                      ],
                    ),
                  DataRow(
                    cells: [
                      DataCell(Text(l10n.peopleWeekTotal)),
                      for (final w in weeks)
                        DataCell(
                          Text(
                            WeightFormat.volume(
                              p.weekTotals
                                  ?.where((t) => t.week == w)
                                  .firstOrNull
                                  ?.volume,
                              unit,
                            ),
                          ),
                        ),
                    ],
                  ),
                ],
              ),
            ),
          ),
        ];
      }),
    );
  }

  Widget _cell(
    BuildContext context,
    AppLocalizations l10n,
    PersonPlanCell? c,
    WeightUnit unit,
  ) => switch (c?.status) {
    PersonPlanCellStatus.done when c?.sessionId != null => InkWell(
      onTap: () =>
          context.push(AppRoutes.personSession(shareId, c!.sessionId!)),
      child: Text(WeightFormat.volume(c?.volume, unit)),
    ),
    PersonPlanCellStatus.live => Text(l10n.peopleUnderWay),
    _ => Text('–', style: _muted),
  };
}

// ---- Body -------------------------------------------------------------------
