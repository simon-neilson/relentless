import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/view_cache.dart';
import '../log/day_data.dart';
import '../stats/body_units.dart';
import '../train/weight_units.dart';
import 'metric_tiles.dart';

/// Your goals and how each is going on a day (FR-GOAL-04). Reloads when an
/// entry is saved, edited or undone, or a habit is ticked, and opens on the
/// copy kept on the phone (NFR-UX-04).
final goalsProvider = StreamProvider.autoDispose.family<GoalsResponse, String>((
  ref,
  date,
) {
  ref.watch(entriesChangedProvider);
  ref.watch(goalsChangedProvider);
  final goals = ref.watch(apiProvider).goals;
  // A goal in kg shows in the body-weight unit (FR-MEAS-02).
  final body = ref.watch(bodyWeightUnitProvider);
  return cachedThenFresh(
    ref,
    'today.goals.$date',
    fetch: () => goals.getGoals(date: date),
    encode: (value) => value.toJson(),
    decode: (json) => GoalsResponse.fromJson((json! as Map).cast()),
  ).map((r) => goalsIn(r, body));
}, retry: (_, _) => null);

/// Bumped when goals change from the phone: a tick, a new order or a goal
/// hidden from Today.
final goalsChangedProvider = NotifierProvider<GoalsChanged, int>(
  GoalsChanged.new,
);

class GoalsChanged extends Notifier<int> {
  @override
  int build() => 0;

  void changed() => state++;
}

/// Today's standard cards in their default order (FR-GOAL-06): last week's
/// story while it shows (FR-COACH-11), what's left, then a line from the
/// coach, then how the day stands (app review, recommendation 11). The same
/// as the server's TodayLayouts.DEFAULT_ORDER.
const defaultTodayCards = [
  'recap',
  'budget',
  'coach',
  'energy',
  'macros',
  'metrics',
  'session',
  'timeline',
];

/// Your week's card on Today (FR-COACH-11), first when a layout doesn't
/// name it yet.
const recapTodayCard = 'recap';

/// Today's layout. Until it loads, or if it can't, the default order with
/// every card shown.
final todayLayoutProvider = StreamProvider.autoDispose<TodayLayout>((ref) {
  ref.watch(goalsChangedProvider);
  final goals = ref.watch(apiProvider).goals;
  return cachedThenFresh(
    ref,
    'today.layout',
    fetch: goals.getTodayLayout,
    encode: (value) => value.toJson(),
    decode: (json) => TodayLayout.fromJson((json! as Map).cast()),
  );
}, retry: (_, _) => null);

/// Today's food cards: they show only while food is part of how the person
/// uses the app, unless they've set them themselves (FR-TRD-12). The server
/// works that out; the same as its TodayLayouts.FOOD_CARDS.
const foodTodayCards = {'budget', 'energy', 'macros'};

/// The standard cards to show, in order: the saved layout, then any card it
/// doesn't name yet, shown. Until the layout loads, the food cards wait for
/// it, since most people don't log food (FR-TRD-12).
List<String> shownTodayCards(TodayLayout? layout) {
  final cards = layout?.cards ?? const <TodayCard>[];
  final named = {for (final card in cards) card.key};
  return [
    // A layout saved before Your week gets it first, as the server does.
    if (!named.contains(recapTodayCard)) recapTodayCard,
    for (final card in cards)
      if (defaultTodayCards.contains(card.key) && (card.shown ?? true))
        card.key,
    for (final key in defaultTodayCards)
      if (key != recapTodayCard &&
          !named.contains(key) &&
          (layout != null || !foodTodayCards.contains(key)))
        key,
  ];
}

/// Every standard card with whether it shows, in order, for Edit Today.
List<TodayCard> allTodayCards(TodayLayout? layout) {
  final cards = [
    for (final card in layout?.cards ?? const <TodayCard>[])
      if (defaultTodayCards.contains(card.key)) card,
  ];
  final named = {for (final card in cards) card.key};
  return [
    if (!named.contains(recapTodayCard))
      const TodayCard(key: recapTodayCard, shown: true),
    ...cards,
    for (final key in defaultTodayCards)
      if (key != recapTodayCard && !named.contains(key))
        foodTodayCards.contains(key)
            ? TodayCard(key: key, shown: layout?.foodInUse ?? false, auto: true)
            : TodayCard(key: key, shown: true),
  ];
}

/// Ticks a habit goal for a day, or unticks it (FR-GOAL-07).
Future<void> tickHabit(
  WidgetRef ref, {
  required String goalId,
  required String date,
  required bool done,
}) async {
  final goals = ref.read(apiProvider).goals;
  if (done) {
    await goals.putGoalsByIdTicksByDate(id: goalId, date: date);
  } else {
    await goals.deleteGoalsByIdTicksByDate(id: goalId, date: date);
  }
  ref.read(goalsChangedProvider.notifier).changed();
}

/// The Metrics card's tiles in order (FR-TRD-09): the saved ones, or the
/// defaults until the layout loads or if it can't.
List<String> todayMetrics(TodayLayout? layout) =>
    layout?.metrics ?? defaultTodayMetrics;

/// Saves the goals' order and which show, the standard cards' layout and
/// the Metrics card's tiles.
Future<void> saveTodayLayout(
  WidgetRef ref, {
  required List<GoalPlace> goals,
  required List<TodayCard> cards,
  required List<String> metrics,
}) async {
  final api = ref.read(apiProvider).goals;
  if (goals.isNotEmpty) {
    await api.putGoalsOrder(body: PlaceGoalsRequest(goals: goals));
  }
  await api.putTodayLayout(
    body: TodayLayout(cards: cards, metrics: metrics),
  );
  ref.read(goalsChangedProvider.notifier).changed();
}

/// [response] with its goals in kg shown in [body]'s unit (FR-MEAS-02).
GoalsResponse goalsIn(GoalsResponse response, WeightUnit body) =>
    body == WeightUnit.kg
    ? response
    : GoalsResponse.fromJson({
        ...response.toJson(),
        'goals': [
          for (final g in response.goals ?? const <GoalProgress>[])
            goalIn(g.toJson(), body),
        ],
      });
