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
import '../../ui/segmented.dart';
import '../stats/stats_format.dart';
import '../train/train_format.dart';
import '../train/weight_units.dart';
import 'people_data.dart';
import 'people_screen.dart' show editPersonLabel, personTitle;

// A person's page, for their manager (FR-SHR-06): Overview, Sessions,
// Exercises, Plan and, when shared, Body. Read-only everywhere: sets aren't
// buttons, and there's no editing, Ask the coach or Add. Each page is read
// when it opens, so each is a look the person sees (FR-SHR-07), and nothing
// is kept once it's off screen.

final _overview = FutureProvider.autoDispose.family<PersonOverview, String>(
  (ref, id) =>
      ref.watch(apiProvider).people.getPeopleByShareIdOverview(shareId: id),
);
final _sessions = FutureProvider.autoDispose.family<PersonSessions, String>(
  (ref, id) =>
      ref.watch(apiProvider).people.getPeopleByShareIdSessions(shareId: id),
);
final _session = FutureProvider.autoDispose
    .family<PersonSession, (String, String)>(
      (ref, ids) => ref
          .watch(apiProvider)
          .people
          .getPeopleByShareIdSessionsBySessionId(
            shareId: ids.$1,
            sessionId: ids.$2,
          ),
    );
final _exercises = FutureProvider.autoDispose.family<PersonExercises, String>(
  (ref, id) =>
      ref.watch(apiProvider).people.getPeopleByShareIdExercises(shareId: id),
);
final _exercise = FutureProvider.autoDispose
    .family<PersonExercise, (String, String)>(
      (ref, ids) => ref
          .watch(apiProvider)
          .people
          .getPeopleByShareIdExercisesByExerciseId(
            shareId: ids.$1,
            exerciseId: ids.$2,
          ),
    );

/// The active block's grid; null when no block of shared sessions runs.
final _plan = FutureProvider.autoDispose.family<PersonPlan?, String>((
  ref,
  id,
) async {
  try {
    return await ref
        .watch(apiProvider)
        .people
        .getPeopleByShareIdPlan(shareId: id);
  } on Object catch (error) {
    if (ApiProblem.from(error).status == 404) return null;
    rethrow;
  }
});
final _body = FutureProvider.autoDispose.family<PersonBody, (String, int)>(
  (ref, args) => ref
      .watch(apiProvider)
      .people
      .getPeopleByShareIdBody(shareId: args.$1, days: args.$2),
);

final _day = DateFormat('EEE d MMM');
final _longDay = DateFormat('EEEE d MMMM');

/// A figure beside its unit: "4,321 lb".
String _weight(AppLocalizations l10n, String figure, WeightUnit unit) =>
    figure == '–' ? figure : '$figure ${unit.symbol(l10n)}';

/// The unit the API named, kg when it named none.
WeightUnit _unit(Object? value) => WeightUnit.from(value) ?? WeightUnit.kg;

String _dayOf(String? iso) {
  final date = iso == null ? null : DateTime.tryParse(iso);
  return date == null ? '–' : _day.format(date);
}

/// The person's page, its tabs over one header.
class PersonScreen extends ConsumerWidget {
  const PersonScreen({super.key, required this.shareId});

  final String shareId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // The header comes from the list, so opening the page logs one look.
    final person = ref
        .watch(peopleProvider)
        .value
        ?.people
        ?.where((p) => p.shareId == shareId)
        .firstOrNull;
    final shares = person?.shares ?? const <String>[];
    final body = shares.contains(l10n.sharingBody);
    final tabs = [
      (l10n.peopleTabOverview, _OverviewTab(shareId: shareId)),
      (l10n.peopleTabSessions, _SessionsTab(shareId: shareId)),
      (l10n.peopleTabExercises, _ExercisesTab(shareId: shareId)),
      (l10n.peopleTabPlan, _PlanTab(shareId: shareId)),
      if (body) (l10n.peopleTabBody, _BodyTab(shareId: shareId)),
    ];
    return DefaultTabController(
      length: tabs.length,
      child: ScreenBackground(
        child: Scaffold(
          backgroundColor: Colors.transparent,
          appBar: AppBar(
            leading: IconButton(
              icon: const Icon(LucideIcons.chevronLeft),
              tooltip: MaterialLocalizations.of(context).backButtonTooltip,
              onPressed: context.pop,
            ),
            title: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(personTitle(person)),
                if (shares.isNotEmpty)
                  Text(
                    l10n.peopleShares(shares.join(', ')),
                    style: TokenText.bodyS.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
              ],
            ),
            actions: [
              if (person != null && person.endedAt == null)
                IconButton(
                  icon: const Icon(LucideIcons.tag),
                  tooltip: l10n.peopleLabel,
                  onPressed: () => editPersonLabel(context, ref, person),
                ),
            ],
            bottom: TabBar(
              isScrollable: true,
              tabAlignment: TabAlignment.start,
              tabs: [for (final (label, _) in tabs) Tab(text: label)],
            ),
          ),
          body: TabBarView(children: [for (final (_, tab) in tabs) tab]),
        ),
      ),
    );
  }
}

/// A tab's scrolling list, clear of the navigation bar.
class _TabList extends StatelessWidget {
  const _TabList({required this.children});

  final List<Widget> children;

  @override
  Widget build(BuildContext context) => ListView(
    padding: const EdgeInsets.fromLTRB(
      TokenLayout.screenPaddingX,
      TokenSpace.s16,
      TokenLayout.screenPaddingX,
      TokenSpace.s24,
    ).clearSystemBar(context),
    children: [
      for (final child in children) ...[
        child,
        const SizedBox(height: TokenLayout.cardGap),
      ],
    ],
  );
}

/// What to show for [value] while it loads or fails.
List<Widget> _loading<T>(
  AsyncValue<T> value,
  AppLocalizations l10n,
  List<Widget> Function(T data) shown,
) => switch (value) {
  AsyncValue(:final value?, hasValue: true) => shown(value),
  AsyncError(:final error) => [
    ErrorMessage(ApiProblem.from(error).message(l10n)),
  ],
  AsyncValue(hasValue: true) => shown(null as T),
  _ => [const Center(child: CircularProgressIndicator())],
};

TextStyle get _muted => TokenText.bodyS.copyWith(color: TokenColors.textMuted);

// ---- Overview ---------------------------------------------------------------

class _OverviewTab extends ConsumerWidget {
  const _OverviewTab({required this.shareId});

  final String shareId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return _TabList(
      children: _loading(ref.watch(_overview(shareId)), l10n, (o) {
        final thisWeek = o.thisWeek ?? const <PersonSessionItem>[];
        final start = DateTime.tryParse(o.weekStart ?? '');
        final weeks = o.weeks ?? const <PersonWeekCount>[];
        final most = [
          1,
          o.weeklyTarget ?? 0,
          for (final w in weeks) w.sessions ?? 0,
        ].reduce((a, b) => a > b ? a : b);
        return [
          GlassCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(l10n.peopleThisWeek, style: TokenText.title),
                Text(
                  weekWords(l10n, thisWeek.length, o.weeklyTarget),
                  style: _muted,
                ),
                if (start != null) ...[
                  const SizedBox(height: TokenSpace.s12),
                  Row(
                    children: [
                      for (var i = 0; i < 7; i++)
                        Expanded(
                          child: _StripDay(
                            day: start.add(Duration(days: i)),
                            sessions: thisWeek,
                          ),
                        ),
                    ],
                  ),
                ],
                const SizedBox(height: TokenSpace.s16),
                Semantics(
                  label: l10n.peopleEightWeeks,
                  child: SizedBox(
                    height: 80,
                    child: Row(
                      crossAxisAlignment: CrossAxisAlignment.end,
                      children: [
                        for (final w in weeks)
                          Expanded(
                            child: Padding(
                              padding: const EdgeInsets.symmetric(
                                horizontal: TokenSpace.s4,
                              ),
                              child: Column(
                                mainAxisAlignment: MainAxisAlignment.end,
                                children: [
                                  Text('${w.sessions ?? 0}', style: _muted),
                                  const SizedBox(height: TokenSpace.s4),
                                  Container(
                                    height: 2 + 50 * (w.sessions ?? 0) / most,
                                    decoration: BoxDecoration(
                                      color: TokenColors.accentLight,
                                      borderRadius: BorderRadius.circular(4),
                                    ),
                                  ),
                                ],
                              ),
                            ),
                          ),
                      ],
                    ),
                  ),
                ),
              ],
            ),
          ),
          if (o.block case final block?)
            GlassCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(block.name ?? '', style: TokenText.title),
                  Text(l10n.peopleBlockWeek(block.week ?? 0, block.weeks ?? 0)),
                  const SizedBox(height: TokenSpace.s8),
                  LinearProgressIndicator(
                    value:
                        (block.sessionsDone ?? 0) /
                        ((block.sessionsPlanned ?? 0) < 1
                            ? 1
                            : block.sessionsPlanned!),
                  ),
                  const SizedBox(height: TokenSpace.s4),
                  Text(
                    l10n.peopleBlockDone(
                      block.sessionsDone ?? 0,
                      block.sessionsPlanned ?? 0,
                    ),
                    style: _muted,
                  ),
                ],
              ),
            ),
          for (final goal in o.goals ?? const <PersonGoal>[])
            _GoalCard(goal: goal),
          GlassCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(l10n.peopleLatestRecords, style: TokenText.title),
                const SizedBox(height: TokenSpace.s8),
                if ((o.records ?? const []).isEmpty)
                  Text(l10n.peopleNoneYet, style: _muted),
                for (final r in o.records ?? const <PersonRecord>[])
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    title: Text(r.exerciseName ?? l10n.peopleSessionVolume),
                    subtitle: Text(_recordKind(l10n, r.kind), style: _muted),
                    trailing: Text(_recordFigure(l10n, r)),
                  ),
              ],
            ),
          ),
        ];
      }),
    );
  }
}

class _StripDay extends StatelessWidget {
  const _StripDay({required this.day, required this.sessions});

  final DateTime day;
  final List<PersonSessionItem> sessions;

  @override
  Widget build(BuildContext context) {
    final iso = DateFormat('yyyy-MM-dd').format(day);
    final done = sessions.where((s) => s.day == iso).toList();
    return Container(
      margin: const EdgeInsets.symmetric(horizontal: 2),
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.chip),
        border: done.isEmpty
            ? null
            : Border.all(color: TokenColors.accentLight),
      ),
      child: Column(
        children: [
          Text(DateFormat.E().format(day).substring(0, 1), style: _muted),
          Text(
            done.isEmpty ? '·' : '${done.length}',
            semanticsLabel: done.map((s) => s.name).join(', '),
          ),
        ],
      ),
    );
  }
}

/// A record's figure in the unit the person lifts in: "143.5 lb",
/// "8 reps at 135 lb", "4,321 lb".
String _recordFigure(AppLocalizations l10n, PersonRecord r) {
  final unit = _unit(r.weightUnit);
  return switch (r.kind) {
    PersonRecordKind.mostRepsAtLoad => l10n.peopleRepsAt(
      r.value?.round() ?? 0,
      _weight(l10n, WeightFormat.load(r.atLoad, unit), unit),
    ),
    PersonRecordKind.heaviestLoad || PersonRecordKind.bestE1rm => _weight(
      l10n,
      WeightFormat.load(r.value, unit),
      unit,
    ),
    _ => _weight(l10n, WeightFormat.volume(r.value, unit), unit),
  };
}

String _recordKind(AppLocalizations l10n, PersonRecordKind? kind) =>
    switch (kind) {
      PersonRecordKind.heaviestLoad => l10n.peopleRecordHeaviest,
      PersonRecordKind.bestE1rm => l10n.peopleRecordE1rm,
      PersonRecordKind.mostRepsAtLoad => l10n.peopleRecordReps,
      _ => l10n.peopleRecordVolume,
    };

class _GoalCard extends StatelessWidget {
  const _GoalCard({required this.goal});

  final PersonGoal goal;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final status = switch (goal.status) {
      PersonGoalStatus.done => l10n.peopleGoalDone,
      PersonGoalStatus.onTrack => l10n.peopleGoalOnTrack,
      PersonGoalStatus.behind => l10n.peopleGoalBehind,
      PersonGoalStatus.offTrack => l10n.peopleGoalOffTrack,
      PersonGoalStatus.toGo => l10n.peopleGoalToGo,
      PersonGoalStatus.tooEarly => l10n.peopleGoalTooEarly,
      PersonGoalStatus.noData => l10n.peopleGoalNoData,
      PersonGoalStatus.paused => l10n.peopleGoalPaused,
      _ => '',
    };
    final due = DateTime.tryParse(goal.due ?? '');
    final milestones = goal.milestones;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(goal.name ?? '', style: TokenText.title),
          const SizedBox(height: TokenSpace.s4),
          Text(
            l10n.peopleGoalOf(
              goal.value == null ? '–' : StatsFormat.oneDp(goal.value),
              StatsFormat.oneDp(goal.target),
              goal.unit ?? '',
            ),
          ),
          const SizedBox(height: TokenSpace.s8),
          LinearProgressIndicator(
            value: (goal.progress ?? 0).clamp(0, 1).toDouble(),
          ),
          const SizedBox(height: TokenSpace.s4),
          Text(
            [
              status,
              if (due != null) l10n.peopleGoalBy(_longDay.format(due)),
              if (milestones?.count case final count? when count > 0)
                l10n.peopleGoalMilestones(milestones?.reached ?? 0, count),
            ].where((s) => s.isNotEmpty).join(' · '),
            style: _muted,
          ),
        ],
      ),
    );
  }
}

// ---- Sessions ---------------------------------------------------------------

class _SessionsTab extends ConsumerWidget {
  const _SessionsTab({required this.shareId});

  final String shareId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return _TabList(
      children: _loading(ref.watch(_sessions(shareId)), l10n, (s) {
        final list = s.sessions ?? const <PersonSessionItem>[];
        final unit = _unit(s.weightUnit);
        final total = list.fold<num>(0, (sum, x) => sum + (x.volume ?? 0));
        final leftOut = list.any((x) => x.bodyweightLeftOut == true);
        return [
          Text(
            [
              l10n.peopleSessionsCount(list.length),
              _weight(l10n, WeightFormat.volume(total, unit), unit),
              if (leftOut) l10n.peopleLeftOut,
            ].join(' · '),
            style: _muted,
          ),
          if (list.isEmpty) Text(l10n.peopleNoSessionsHere, style: _muted),
          if (list.isNotEmpty)
            GlassCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  for (final (i, session) in list.indexed) ...[
                    if (i > 0) const Divider(height: 1),
                    ListTile(
                      title: Text(session.name ?? ''),
                      subtitle: Text(
                        [
                          _dayOf(session.day),
                          ?session.type,
                          if (session.weekNo case final week?)
                            l10n.peopleWeekNo(week),
                        ].join(' · '),
                        style: _muted,
                      ),
                      trailing: Text(
                        '${_weight(l10n, WeightFormat.volume(session.volume, unit), unit)}'
                        '${session.bodyweightLeftOut == true ? ' *' : ''}',
                      ),
                      onTap: () => context.push(
                        AppRoutes.personSession(shareId, session.id!),
                      ),
                    ),
                  ],
                ],
              ),
            ),
        ];
      }),
    );
  }
}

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
        final s = d.session;
        if (s == null) return const [];
        final minutes = s.startedAt != null && s.endedAt != null
            ? s.endedAt!.difference(s.startedAt!).inMinutes
            : null;
        return [
          GlassCard(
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
                  Text(
                    '${h.name}: ${TrainFormat.load(h.value)} ${h.unit ?? ''}',
                  ),
              ],
            ),
          ),
          for (final e in d.exercises ?? const <PersonSessionExercise>[])
            GlassCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  InkWell(
                    onTap: () => context.push(
                      AppRoutes.personExercise(shareId, e.exerciseId!),
                    ),
                    child: Text(e.name ?? '', style: TokenText.title),
                  ),
                  const SizedBox(height: TokenSpace.s8),
                  for (final set in e.sets ?? const <PersonSet>[])
                    Padding(
                      padding: const EdgeInsets.symmetric(
                        vertical: TokenSpace.s4,
                      ),
                      child: Row(
                        children: [
                          SizedBox(
                            width: 72,
                            child: Text(
                              [
                                '${set.setNo ?? ''}',
                                if (set.kind case final kind?
                                    when kind != PersonSetKind.working)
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
                                          const <
                                            PersonSessionExerciseMeasuresItem
                                          >[])
                                    m.value,
                                ],
                                set,
                                e.unit,
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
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
            ),
        ];
      }),
    );
  }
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
  final parts = <String>[];
  final amount = set.enteredAmount ?? set.loadEntered;
  final typedIn = _unit(set.enteredUnit).symbol(l10n);
  if (measures.contains('WEIGHT') && measures.contains('REPS')) {
    parts.add(TrainFormat.set(amount, set.reps, unit: typedIn));
  } else {
    if (measures.contains('WEIGHT') && amount != null) {
      parts.add('${TrainFormat.load(amount)} $typedIn');
    }
    if (measures.contains('REPS')) parts.add(l10n.peopleReps(set.reps ?? 0));
  }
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

// ---- Exercises --------------------------------------------------------------

class _ExercisesTab extends ConsumerWidget {
  const _ExercisesTab({required this.shareId});

  final String shareId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return _TabList(
      children: _loading(ref.watch(_exercises(shareId)), l10n, (x) {
        final list = x.exercises ?? const <PersonExerciseItem>[];
        if (list.isEmpty) return [Text(l10n.peopleNoExercises, style: _muted)];
        return [
          GlassCard(
            padding: EdgeInsets.zero,
            child: Column(
              children: [
                for (final (i, e) in list.indexed) ...[
                  if (i > 0) const Divider(height: 1),
                  ListTile(
                    title: Text(e.name ?? ''),
                    subtitle: Text(
                      [
                        l10n.peopleSessionsCount(e.sessions ?? 0),
                        l10n.peopleLastDone(_dayOf(e.lastDone)),
                      ].join(' · '),
                      style: _muted,
                    ),
                    trailing: Text(switch (e.lastBest) {
                      null => '–',
                      final best => TrainFormat.set(
                        best.enteredAmount ?? best.loadEntered,
                        best.reps,
                        unit: _unit(best.enteredUnit).symbol(l10n),
                      ),
                    }),
                    onTap: () => context.push(
                      AppRoutes.personExercise(shareId, e.exerciseId!),
                    ),
                  ),
                ],
              ],
            ),
          ),
        ];
      }),
    );
  }
}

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

class _BodyTab extends ConsumerStatefulWidget {
  const _BodyTab({required this.shareId});

  final String shareId;

  @override
  ConsumerState<_BodyTab> createState() => _BodyTabState();
}

class _BodyTabState extends ConsumerState<_BodyTab> {
  int _days = 90;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return _TabList(
      children: [
        Segmented<int>(
          semanticLabel: l10n.peopleOver,
          segments: [
            (30, l10n.peopleDays(30)),
            (90, l10n.peopleDays(90)),
            (180, l10n.peopleDays(180)),
            (365, l10n.peopleAYear),
          ],
          selected: _days,
          onSelected: (days) => setState(() => _days = days),
        ),
        ..._loading(ref.watch(_body((widget.shareId, _days))), l10n, (b) {
          final trends = [
            if (b.weight case final w?)
              (
                label: w.label,
                latest: w.latest,
                change: w.change,
                unit: w.unit,
                series: w.series,
              ),
            for (final m in b.measurements ?? const <PersonTrend>[])
              (
                label: m.label,
                latest: m.latest,
                change: m.change,
                unit: m.unit,
                series: m.series,
              ),
          ];
          if (trends.isEmpty) return [Text(l10n.peopleNoBody, style: _muted)];
          return [
            for (final t in trends)
              GlassCard(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(t.label ?? '', style: TokenText.title),
                    Text(
                      '${StatsFormat.oneDp(t.latest)} ${t.unit ?? ''}  '
                      '${StatsFormat.change(t.change)}',
                    ),
                    const SizedBox(height: TokenSpace.s8),
                    for (final point
                        in (t.series ?? const <PersonPoint>[])
                            .where((p) => p.value != null)
                            .toList()
                            .reversed
                            .take(5))
                      _Figure(
                        _dayOf(point.date),
                        '${StatsFormat.oneDp(point.value)} ${t.unit ?? ''}',
                      ),
                  ],
                ),
              ),
          ];
        }),
      ],
    );
  }
}

/// A pushed page under the person: a session or an exercise.
class _DetailPage extends StatelessWidget {
  const _DetailPage({required this.title, required this.children});

  final String title;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) => ScreenBackground(
    child: Scaffold(
      backgroundColor: Colors.transparent,
      appBar: AppBar(
        leading: IconButton(
          icon: const Icon(LucideIcons.chevronLeft),
          tooltip: MaterialLocalizations.of(context).backButtonTooltip,
          onPressed: context.pop,
        ),
        title: Text(title),
      ),
      body: _TabList(children: children),
    ),
  );
}
