import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/settings/menu_settings_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Made-up categories: one whose type records weight and reps, two that
/// record time.
Map<String, Object?> _catalog() {
  final starter = FakeBackend.starterSessionCatalog();
  Map<String, Object?> category(String key, String name, List<String> types) =>
      {
        'id': 'cat-$key',
        'key': key,
        'name': name,
        'icon': 'star',
        'burnsEnergy': false,
        'exercise': false,
        'archived': false,
        'metrics': <Object?>[],
        'types': [
          for (final type in types)
            {
              'id': 'type-${type.toLowerCase().replaceAll(' ', '-')}',
              'key': type.toLowerCase().replaceAll(' ', '_'),
              'name': type,
              'icon': 'star',
              'setRecords': ['time'],
              'archived': false,
              'metrics': <Object?>[],
            },
        ],
      };
  return {
    ...starter,
    'categories': [
      ...(starter['categories']! as List),
      category('kitecraft', 'Kitecraft', ['Line work', 'Knotting']),
      category('driftcraft', 'Driftcraft', ['Raft tying']),
    ],
  };
}

FakeBackend _backend(List<String> menu) {
  final backend = FakeBackend();
  final catalog = _catalog();
  backend.handlers['GET /api/v1/session-categories'] = (_) =>
      FakeBackend.json(200, catalog);
  backend.handlers['PUT /api/v1/session-categories/menu'] = (request) {
    backend.menu = FakeBackend.arrangedMenu(
      (request.body! as Map)['categories'] as List,
      catalog,
    );
    return FakeBackend.json(200, backend.menu);
  };
  backend.menu = FakeBackend.arrangedMenu([
    for (final id in menu) {'categoryId': id},
  ], catalog);
  return backend;
}

void main() {
  testWidgets('two categories each have a button, and the bar has six', (
    tester,
  ) async {
    await tester.pumpApp(backend: _backend(['cat-workout', 'cat-kitecraft']));
    await tester.skipSplash();

    final labels = ['Today', 'Log', 'Workout', 'Kitecraft', 'Trends', 'Coach'];
    for (final (index, label) in labels.indexed) {
      expect(
        find.bySemanticsLabel('$label, tab ${index + 1} of 6'),
        findsOneWidget,
      );
    }
  });

  testWidgets(
    'with three, the first keeps its button and More holds the rest; a '
    "category's screen starts a session of its main type",
    (tester) async {
      tester.usePhoneScreen();
      final backend = _backend([]);
      backend.menu = FakeBackend.arrangedMenu([
        {'categoryId': 'cat-kitecraft', 'mainTypeId': 'type-knotting'},
        {'categoryId': 'cat-workout'},
        {'categoryId': 'cat-driftcraft'},
      ], _catalog());
      backend.handlers['POST /api/v1/workouts'] = (request) =>
          FakeBackend.json(201, {
            'id': (request.body! as Map)['id'],
            'name': (request.body! as Map)['name'],
            'exercises': <Object?>[],
          });
      await tester.pumpApp(backend: backend);
      await tester.skipSplash();

      expect(find.bySemanticsLabel('Kitecraft, tab 3 of 6'), findsOneWidget);
      expect(find.bySemanticsLabel('More, tab 4 of 6'), findsOneWidget);
      expect(find.bySemanticsLabel(RegExp('^Workout, tab')), findsNothing);

      await tester.tap(find.bySemanticsLabel('More, tab 4 of 6'));
      await tester.settle();
      expect(find.text('Driftcraft'), findsOneWidget);
      expect(find.text('Main: Strength'), findsOneWidget);
      expect(find.text('Arrange the menu'), findsOneWidget);
      await tester.tap(find.text('Driftcraft'));
      await tester.settle();
      // Its own screen, with no blocks: its types record time.
      expect(find.text('Driftcraft'), findsWidgets);
      expect(find.text('Start Raft tying'), findsOneWidget);
      expect(find.text('Build a block'), findsNothing);

      await tester.tap(find.bySemanticsLabel('Kitecraft, tab 3 of 6'));
      await tester.settle();
      await tester.tapText('Start Knotting');
      final start = backend.sentTo('POST /api/v1/workouts').single.body! as Map;
      expect(start['name'], 'Knotting');
      expect(start['sessionTypeId'], 'type-knotting');
    },
  );

  testWidgets(
    'with nothing in the menu there is no category button, and Add what you '
    'do puts one in',
    (tester) async {
      tester.usePhoneScreen();
      final backend = _backend([]);
      await tester.pumpApp(backend: backend);
      await tester.skipSplash();

      expect(find.bySemanticsLabel('Trends, tab 3 of 4'), findsOneWidget);
      await tester.tapText('Choose what you do');
      expect(find.byType(MenuSettingsScreen), findsOneWidget);
      expect(find.text('NOT IN THE MENU'), findsOneWidget);

      await tester.tap(find.byTooltip('Put Kitecraft in the menu'));
      await tester.settle();
      final sent =
          backend.sentTo('PUT /api/v1/session-categories/menu').single.body!
              as Map;
      expect(sent['categories'], [
        {'categoryId': 'cat-kitecraft'},
      ]);
      expect(find.byTooltip('Take Kitecraft out of the menu'), findsOneWidget);

      await tester.tap(find.byTooltip('Back'));
      await tester.settle();
      expect(find.bySemanticsLabel('Kitecraft, tab 3 of 5'), findsOneWidget);
      expect(find.text('Choose what you do'), findsNothing);
    },
  );

  testWidgets('Settings → Menu moves a category up and sets its main type', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = _backend(['cat-workout', 'cat-kitecraft']);
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.settle();
    await tester.tapText('Sessions & training');
    await tester.tapText('Your session categories in the bottom bar');

    await tester.tap(find.byTooltip('Move Kitecraft up'));
    await tester.settle();
    expect(
      (backend.sentTo('PUT /api/v1/session-categories/menu').last.body!
          as Map)['categories'],
      [
        {'categoryId': 'cat-kitecraft', 'mainTypeId': 'type-line-work'},
        {'categoryId': 'cat-workout', 'mainTypeId': 'type-strength'},
      ],
    );

    await tester.tap(find.text('Kitecraft'));
    await tester.settle();
    expect(find.text('Main type for Kitecraft'), findsOneWidget);
    await tester.tap(find.text('Knotting'));
    await tester.settle();
    expect(
      (backend.sentTo('PUT /api/v1/session-categories/menu').last.body!
          as Map)['categories'],
      [
        {'categoryId': 'cat-kitecraft', 'mainTypeId': 'type-knotting'},
        {'categoryId': 'cat-workout', 'mainTypeId': 'type-strength'},
      ],
    );
    expect(find.text('Main: Knotting'), findsOneWidget);
  });
}
