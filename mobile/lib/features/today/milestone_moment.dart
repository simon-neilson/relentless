import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';
import '../../l10n/app_localizations.dart';
import '../../ui/moments.dart';
import '../stats/stats_format.dart';
import 'goals_card.dart';

/// A milestone reached, played once at the top of Today (FR-GOAL-20): smaller
/// than a goal's moment, and nothing waits on an answer. It stays for
/// [MilestoneMoments.days] days, or until closed, while the row shows the
/// next milestone.

/// A milestone reached and the goal it's on.
typedef ReachedMilestone = ({GoalProgress goal, GoalMilestone milestone});

/// The milestones reached on or a few days before [day], newest first, one a
/// goal: the goal itself reached is a goal's moment, not this one.
List<ReachedMilestone> recentMilestones(
  List<GoalProgress> goals,
  DateTime day,
) {
  final found = <(DateTime, ReachedMilestone)>[];
  final from = day.subtract(const Duration(days: MilestoneMoments.days - 1));
  for (final goal in goals) {
    if (_latestReached(goal, day, from) case (final on, final latest)) {
      found.add((on, (goal: goal, milestone: latest)));
    }
  }
  found.sort((a, b) => b.$1.compareTo(a.$1));
  return [for (final f in found) f.$2];
}

/// A goal's latest milestone reached between [from] and [day], and when; the
/// goal itself reached isn't one.
(DateTime, GoalMilestone)? _latestReached(
  GoalProgress goal,
  DateTime day,
  DateTime from,
) {
  (DateTime, GoalMilestone)? latest;
  for (final m in goal.milestones?.items ?? const <GoalMilestone>[]) {
    final on = _reachedOn(m);
    if (on == null || on.isAfter(day) || on.isBefore(from)) continue;
    if (latest == null || !on.isBefore(latest.$1)) latest = (on, m);
  }
  return latest;
}

/// When a milestone before the goal itself was reached, or null.
DateTime? _reachedOn(GoalMilestone m) {
  if (m.state != GoalMilestoneState.reached || (m.last ?? false)) return null;
  return m.reachedOn == null ? null : ApiDate.parse(m.reachedOn!);
}

/// Which milestone moments have played, and which were closed, on this phone.
/// Keys hold the goal's id and the milestone's number and date, nothing about
/// the figures.
class MilestoneMoments {
  MilestoneMoments(this._store);

  /// How long a milestone's moment stays on Today.
  static const days = 3;

  /// How many keys are kept; older ones fall off.
  static const _kept = 40;

  final SharedPreferencesWithCache _store;

  static String key(ReachedMilestone r) =>
      '${r.goal.id}:${r.milestone.number}:${r.milestone.due}';

  List<String> get _all =>
      _store.getStringList(DeviceKeys.milestoneMoments) ?? const [];

  bool played(ReachedMilestone r) => _all.contains('played:${key(r)}');

  bool closed(ReachedMilestone r) => _all.contains('closed:${key(r)}');

  Future<void> markPlayed(ReachedMilestone r) => _add('played:${key(r)}');

  Future<void> close(ReachedMilestone r) => _add('closed:${key(r)}');

  Future<void> _add(String entry) async {
    final all = [..._all];
    if (all.contains(entry)) return;
    all.add(entry);
    await _store.setStringList(
      DeviceKeys.milestoneMoments,
      all.length > _kept ? all.sublist(all.length - _kept) : all,
    );
  }
}

final milestoneMomentsProvider = Provider<MilestoneMoments>(
  (ref) => MilestoneMoments(ref.watch(deviceStoreProvider)),
);

final _day = DateFormat('d MMM');

/// The newest milestone reached that hasn't been closed, as a moment; it
/// plays the first time it shows on this phone.
class MilestoneMomentCard extends ConsumerStatefulWidget {
  const MilestoneMomentCard({
    super.key,
    required this.goals,
    required this.day,
  });

  final List<GoalProgress> goals;
  final DateTime day;

  @override
  ConsumerState<MilestoneMomentCard> createState() =>
      _MilestoneMomentCardState();
}

class _MilestoneMomentCardState extends ConsumerState<MilestoneMomentCard> {
  /// Whether each moment plays, decided once when it first shows.
  final _play = <String, bool>{};

  @override
  Widget build(BuildContext context) {
    final moments = ref.watch(milestoneMomentsProvider);
    final shown = recentMilestones(
      widget.goals,
      widget.day,
    ).where((r) => !moments.closed(r)).firstOrNull;
    if (shown == null) return const SizedBox.shrink();
    final key = MilestoneMoments.key(shown);
    final play = _play.putIfAbsent(key, () {
      final first = !moments.played(shown);
      if (first) moments.markPlayed(shown);
      return first;
    });
    final l10n = AppLocalizations.of(context);
    final goal = shown.goal;
    final m = shown.milestone;
    final unit = goal.unit ?? '';
    final count = goal.milestones?.count ?? 0;
    final early = m.daysEarly ?? 0;
    final when = early < 0
        ? l10n.milestoneMomentLate(-early)
        : l10n.milestoneMomentEarly(early);
    final after = _after(goal, m);
    return Padding(
      key: ValueKey('milestoneMoment-$key'),
      padding: const EdgeInsets.only(bottom: 12),
      child: ReachedMoment(
        size: MomentSize.milestone,
        play: play,
        label: l10n.milestoneOf(m.number ?? 0, count),
        figure: goalAmount(m.value, unit),
        unit: unit.isEmpty ? null : unit,
        subtitle: TextSpan(text: '${goal.name ?? ''} · $when'),
        facts: [
          (
            value: l10n.milestonesReached(goal.milestones?.reached ?? 0, count),
            label: l10n.milestonesLabel.toLowerCase(),
          ),
          if (after != null)
            (
              value: '${goalAmount(after.value, unit)} $unit'.trim(),
              label: after.last ?? false
                  ? l10n.milestoneMomentGoalBy(_date(after.due))
                  : l10n.milestoneMomentNextBy(_date(after.due)),
            ),
        ],
        actions: [
          TextButton(
            key: const ValueKey('milestoneMomentClose'),
            onPressed: () async {
              await moments.close(shown);
              if (mounted) setState(() {});
            },
            child: Text(l10n.milestoneMomentClose),
          ),
        ],
      ),
    );
  }

  /// What comes after [m]: the next milestone to reach, or the goal.
  static GoalMilestone? _after(GoalProgress goal, GoalMilestone m) {
    final items = goal.milestones?.items ?? const <GoalMilestone>[];
    return items
        .where(
          (i) =>
              (i.number ?? 0) > (m.number ?? 0) &&
              i.state != GoalMilestoneState.reached,
        )
        .firstOrNull;
  }

  static String _date(String? text) =>
      text == null ? '' : _day.format(ApiDate.parse(text));
}
