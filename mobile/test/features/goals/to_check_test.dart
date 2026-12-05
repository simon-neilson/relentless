import 'package:flutter_test/flutter_test.dart';

import '../../helpers/api_spec.dart';

import 'package:material_ui/material_ui.dart'
    show Scrollable, TextButton, ValueKey;
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/goals/goal_changes.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// To check and what changed first on Today in the Goals layout (FR-TRD-15,
/// FR-TRD-16), with made-up goals.
void main() {
  Map<String, Object?> goal(
    String id,
    String name, {
    String status = 'ON_TRACK',
    List<String> history = const ['ON_TRACK'],
    List<String> actions = const [],
  }) => {
    'id': id,
    'sectionId': 'sec-goals',
    'name': name,
    'kind': 'MEASURED',
    'metric': 'activity.steps',
    'comparator': 'AT_LEAST',
    'target': 8000,
    'unit': 'steps',
    'cadence': 'DAILY',
    'showOnToday': true,
    'value': 6000,
    'status': status,
    'severity': 0.0,
    'progress': 0.75,
    'periodFrom': '2026-06-15',
    'periodTo': '2026-06-15',
    'streak': 0,
    'history': history,
    'summary': name,
    'actions': actions,
  };

  Map<String, Object?> check(
    String key,
    String kind,
    String since, {
    Map<String, Object?>? about,
    List<String> actions = const [],
    String? draftId,
    String? title,
    String? day,
  }) => {
    'key': key,
    'kind': kind,
    'since': since,
    'goal': about,
    'actions': actions,
    'draftId': draftId,
    'title': title,
    'day': day,
  };

  group('what changed comes first', () {
    GoalProgress progress(Map<String, Object?> json) =>
        GoalProgress.fromJson(apiJson('GoalProgress', json));

    test('slipped and back on track move up, the rest keep their order', () {
      final goals = [
        progress(goal('a', 'Steady')),
        progress(goal('b', 'Back', history: ['BEHIND'])),
        progress(goal('c', 'Slipped', status: 'OFF_TRACK')),
        progress(goal('d', 'Also steady')),
      ];

      final ordered = changedFirstOf(goals, '2026-06-15');

      expect(ordered.map((g) => g.id), ['c', 'b', 'a', 'd']);
      expect(goalChange(goals[1], '2026-06-15'), GoalChange.backOnTrack);
      expect(goalChange(goals[0], '2026-06-15'), isNull);
    });

    test('a goal reached today comes before anything else', () {
      final goals = [
        progress(goal('a', 'Slipped', status: 'BEHIND')),
        progress(goal('b', 'Done', status: 'DONE')),
      ];

      expect(changedFirstOf(goals, '2026-06-15').first.id, 'b');
    });
  });

  testWidgets('To check shows three items newest first, then See all', (
    tester,
  ) async {
    final reached = goal(
      'g1',
      'Ten thousand',
      status: 'DONE',
      actions: ['KEEP', 'RAISE', 'RETIRE'],
    );
    final backend = FakeBackend(settings: {'ui.goalsLayout': true})
      ..goals.add(reached);
    backend.handlers['GET /api/v1/today/checks'] = (request) =>
        FakeBackend.json(200, {
          'date': request.options.queryParameters['date'],
          'items': [
            check(
              'goal:goal_reached:g1',
              'GOAL_REACHED',
              '2026-06-15',
              about: reached,
              actions: ['KEEP', 'RAISE', 'RETIRE'],
            ),
            check(
              'draft:d1',
              'DRAFT',
              '2026-06-14',
              draftId: 'd1',
              title: 'Last week',
            ),
            check(
              'coach:c1',
              'COACH_QUESTION',
              '2026-06-13',
              day: '2026-06-13',
            ),
            check(
              'draft:d2',
              'DRAFT',
              '2026-06-12',
              draftId: 'd2',
              title: 'Older import',
            ),
          ],
        });
    tester.usePhoneScreen();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.settle();
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('toCheckSeeAll')),
      200,
      scrollable: find.byType(Scrollable).first,
    );

    expect(find.text('TO CHECK'), findsOneWidget);
    expect(find.text('Ten thousand: reached'), findsOneWidget);
    expect(find.text('Keep it'), findsWidgets);
    expect(find.text('Last week: ready to review'), findsOneWidget);
    expect(
      find.text('The coach asked you something on 13 June'),
      findsOneWidget,
    );
    expect(find.text('Older import: ready to review'), findsNothing);

    // The button sits under the bar at the end of the scroll, so press it.
    tester
        .widget<TextButton>(find.byKey(const ValueKey('toCheckSeeAll')))
        .onPressed!();
    await tester.settle();
    expect(find.text('Older import: ready to review'), findsOneWidget);
    await tester.pump(const Duration(seconds: 2));
  });

  testWidgets('a goal suggested from Your coach waits on Today in the standard '
      'layout, and Confirm sends it (D78)', (tester) async {
    Map<String, Object?> target(String id, String summary, int version) => {
      'id': id,
      'sectionId': 'sec-goals',
      'sectionTitle': 'Goals & phases',
      'name': 'Target weight',
      'summary': summary,
      'status': id == 't-new' ? 'PROPOSED' : 'CONFIRMED',
      'version': version,
    };
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/today/checks'] = (request) =>
        FakeBackend.json(200, {
          'date': request.options.queryParameters['date'],
          'items': [
            {
              ...check('target:t-new', 'GOAL_TO_CONFIRM', '2026-06-15'),
              'target': target(
                't-new',
                'Target weight: at most 80 kg by 1 Mar',
                1,
              ),
              'replaces': target('t-old', 'Target weight: at most 80 kg', 3),
            },
            {
              ...check('target:t-steps', 'GOAL_TO_CONFIRM', '2026-06-14'),
              'target': target('t-steps', 'Daily steps: at least 8,000', 1),
              'replaces': null,
            },
          ],
        });
    backend.handlers['PATCH /api/v1/context/targets/t-new'] = (_) =>
        FakeBackend.json(200, target('t-old', 'changed', 4));
    tester.usePhoneScreen();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.settle();
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('toCheck-target:t-new-CONFIRMED')),
      200,
      scrollable: find.byType(Scrollable).first,
    );

    expect(
      find.text(
        'Change a goal to Target weight: at most 80 kg by 1 Mar. It was '
        'Target weight: at most 80 kg.',
      ),
      findsOneWidget,
    );
    expect(
      find.text('New goal from Goals & phases: Daily steps: at least 8,000'),
      findsOneWidget,
    );

    tester
        .widget<TextButton>(
          find.byKey(const ValueKey('toCheck-target:t-new-CONFIRMED')),
        )
        .onPressed!();
    await tester.settle();
    final sent = backend.sentTo('PATCH /api/v1/context/targets/t-new');
    expect(sent, hasLength(1));
    expect(sent.single.body, {'expectedVersion': 1, 'status': 'CONFIRMED'});
    await tester.pump(const Duration(seconds: 2));
  });
}
