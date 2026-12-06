import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/coach/interview_screen.dart';
import 'package:relentless/features/health_connect/sync/health_connect_screen.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/setup/setup_coach_screen.dart';
import 'package:relentless/features/setup/setup_kinds_screen.dart';
import 'package:relentless/features/shell/app_shell.dart';
import 'package:relentless/features/today/getting_started_card.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

void main() {
  /// Signs in someone new and skips the Quick profile.
  Future<FakeBackend> pastQuickProfile(
    WidgetTester tester, {
    FakeBackend? backend,
  }) async {
    tester.usePhoneScreen();
    backend ??= FakeBackend(profileComplete: false);
    backend.menu = {'categories': <Object?>[], 'arranged': false};
    await tester.pumpApp(backend: backend, profileComplete: false);
    await tester.skipSplash();
    await tester.tapText('Skip for now');
    return backend;
  }

  /// Goes past What do you do? with nothing chosen.
  Future<void> pastKinds(WidgetTester tester) async {
    await tester.tapText('None of these for now');
  }

  test('the main type comes first, then categories in the order ticked', () {
    SessionCategoryView category(String id, List<String> types) =>
        SessionCategoryView(
          archived: false,
          burnsEnergy: false,
          clinicianPlans: false,
          exercise: false,
          metrics: const [],
          prompts: const [],
          id: id,
          types: [
            for (final t in types)
              SessionTypeView(
                aliases: const [],
                archived: false,
                burnsEnergy: false,
                exercise: false,
                metrics: const [],
                ownSwitches: false,
                prompts: const [],
                setRecords: const [],
                totals: const [],
                id: t,
              ),
          ],
        );
    final categories = [
      category('a', ['a1', 'a2']),
      category('b', ['b1']),
      category('c', ['c1']),
    ];
    List<Object?> menu(List<String> ticked, String? main) => [
      for (final e in menuFromTicks(categories, ticked, main))
        (e.categoryId, e.mainTypeId),
    ];

    expect(menu(['a2', 'b1', 'a1'], 'a2'), [('a', 'a2'), ('b', 'b1')]);
    expect(menu(['a2', 'b1', 'a1'], 'a1'), [('a', 'a1'), ('b', 'b1')]);
    expect(menu(['a2', 'c1', 'b1'], 'b1'), [
      ('b', 'b1'),
      ('a', 'a2'),
      ('c', 'c1'),
    ]);
    expect(menu([], null), isEmpty);
  });

  group("onboarding's last steps (SPEC §7.4)", () {
    testWidgets('What do you do? ticks nothing for you, and what you tick is '
        'the menu, the first ticked its main type', (tester) async {
      final backend = await pastQuickProfile(tester);

      expect(find.byType(SetupKindsScreen), findsOneWidget);
      expect(find.byTooltip('Back'), findsNothing);
      expect(find.text('Strength'), findsOneWidget);
      expect(find.text('Strength · Main'), findsNothing);

      await tester.tapText('Strength');
      expect(find.text('Strength · Main'), findsOneWidget);
      await tester.tapText('Continue');

      final sent =
          backend.sentTo('PUT /api/v1/session-categories/menu').single.body!
              as Map;
      expect(sent['categories'], [
        {'categoryId': 'cat-workout', 'mainTypeId': 'type-strength'},
      ]);
      expect(find.byType(HealthConnectScreen), findsOneWidget);
    });

    testWidgets('What do you do? offers only the starters marked for setup, '
        'and any of your own (D81)', (tester) async {
      final backend = FakeBackend(profileComplete: false);
      final starter = FakeBackend.starterSessionCatalog();
      Map<String, Object?> category(String id, String name, bool? setup) => {
        'id': id,
        'key': id,
        'name': name,
        'icon': 'book',
        'burnsEnergy': false,
        'exercise': false,
        'archived': false,
        'metrics': <Object?>[],
        'setup': setup,
        'types': [
          {
            'id': '$id-type',
            'key': '$id-type',
            'name': '$name type',
            'icon': 'book',
            'setRecords': <Object?>[],
            'archived': false,
            'metrics': <Object?>[],
          },
        ],
      };
      backend.handlers['GET /api/v1/session-categories'] = (_) =>
          FakeBackend.json(200, {
            ...starter,
            'categories': [
              ...(starter['categories']! as List),
              category('later', 'Offered later', false),
              category('own', 'Their own', null),
            ],
          });
      await pastQuickProfile(tester, backend: backend);

      expect(find.text('Strength'), findsOneWidget);
      expect(find.text('Offered later type'), findsNothing);
      expect(find.text('Their own type'), findsOneWidget);
    });

    testWidgets('devices, then Build your coach, then Getting started', (
      tester,
    ) async {
      final backend = await pastQuickProfile(tester);
      await pastKinds(tester);
      // None of these for now leaves the menu empty, not following what's
      // done.
      expect(
        (backend.sentTo('PUT /api/v1/session-categories/menu').single.body!
            as Map)['categories'],
        isEmpty,
      );

      // Connect the watch and phone, with no way back.
      expect(find.byType(HealthConnectScreen), findsOneWidget);
      expect(find.text('Connect your watch and phone'), findsOneWidget);
      expect(find.byTooltip('Back'), findsNothing);
      await tester.tap(find.byKey(const ValueKey('setupDevicesNext')));
      await tester.settle();

      // Then one thing to start with.
      expect(find.byType(SetupCoachScreen), findsOneWidget);
      // Goals, and only goals (FR-ACC-10).
      expect(find.text('Set my goals'), findsOneWidget);
      expect(find.text('How you like to be coached'), findsNothing);
      await tester.tapText("I'll do it later");

      expect(find.byType(AppShell), findsOneWidget);
      expect(find.byType(GettingStartedCard), findsOneWidget);
      expect(find.text('0 of 4 done'), findsOneWidget);
      expect(find.text('Tell your coach your goals'), findsOneWidget);

      await tester.tapText('Hide this');
      expect(find.byType(GettingStartedCard), findsNothing);
    });

    testWidgets('Set my goals opens the goals interview', (tester) async {
      await pastQuickProfile(tester);
      await pastKinds(tester);
      await tester.tap(find.byKey(const ValueKey('setupDevicesNext')));
      await tester.settle();

      await tester.tapText('Set my goals');

      expect(find.byType(InterviewScreen), findsOneWidget);
    });

    testWidgets('someone already set up never sees them', (tester) async {
      tester.usePhoneScreen();
      await tester.pumpApp();
      await tester.skipSplash();

      expect(find.byType(AppShell), findsOneWidget);
      expect(find.byType(GettingStartedCard), findsNothing);
    });
  });
}
