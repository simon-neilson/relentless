import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/core/sync/change_check.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/log/library_screen.dart';
import 'package:relentless/features/log/measurement_types_screen.dart';
import 'package:relentless/ui/gradient_button.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_log_backend.dart';
import 'log_test_helpers.dart';

void main() {
  /// Opens [item] from its shortcut on the Log tab.
  Future<FakeLogBackend> openFromMenu(
    WidgetTester tester,
    String item, {
    void Function(FakeLogBackend log)? prepare,
  }) async {
    final log = await openLog(tester, prepare: prepare);
    await tester.tap(find.text(item));
    await tester.settle();
    return log;
  }

  group('the library (FR-FOOD-05, FR-ACT-04)', () {
    void withLibrary(FakeLogBackend log) {
      log
        ..libraryFood('Usual porridge', kcal: 350)
        ..suggestions = {
          'foods': [
            {
              'description': 'Flat white',
              'times': 6,
              'example': {
                'kind': 'FOOD',
                'description': 'Flat white',
                'food': {'kcal': 120},
              },
              'food': {
                'name': 'Flat white',
                'basis': 'PER_PIECE',
                'kcal': 120,
                'provenance': 'ESTIMATED',
              },
            },
          ],
          'meals': [
            {
              'descriptions': ['Toast', 'Eggs'],
              'times': 4,
              'mealSlot': 'BREAKFAST',
            },
          ],
        }
        ..serveLibrary();
    }

    testWidgets('lists the foods; one can be edited', (tester) async {
      final log = await openFromMenu(
        tester,
        'Your library',
        prepare: withLibrary,
      );
      expect(find.byType(LibraryScreen), findsOneWidget);
      expect(find.text('Usual porridge'), findsOneWidget);
      expect(find.text('350 kcal per serving'), findsOneWidget);
      final id = log.libraryFoods.single['id'];

      await tester.tap(find.text('Usual porridge'));
      await tester.settle();
      await tester.enterText(find.widgetWithText(TextField, 'Energy'), '380');
      await tester.tap(find.text('Save'));
      await tester.settle();

      final sent =
          log.backend.sentTo('PUT /api/v1/library/foods/$id').single.body!
              as Json;
      expect(sent['name'], 'Usual porridge');
      expect(sent['kcal'], 380);
      expect(sent['basis'], 'PER_SERVING');
      // With the version it was made from (FR-SYNC-05).
      expect(sent['expectedVersion'], 1);
      expect(find.text('380 kcal per serving'), findsOneWidget);
    });

    testWidgets('a food changed on another device shows here (FR-SYNC-03)', (
      tester,
    ) async {
      final log = await openFromMenu(
        tester,
        'Your library',
        prepare: withLibrary,
      );
      final food = log.libraryFoods.single;
      expect(find.text('350 kcal per serving'), findsOneWidget);

      // The web changes it, and the change check names it.
      food
        ..['kcal'] = 360
        ..['version'] = 2;
      log.backend.syncChanges.add({
        'kind': 'foodItem',
        'id': food['id'],
        'version': 9,
        'deleted': false,
      });
      final changes = ProviderScope.containerOf(
        tester.element(find.byType(LibraryScreen)),
      ).read(changeCheckProvider.notifier);
      for (var i = 0; i < 2; i++) {
        unawaited(changes.check(now: true));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 100));
      }
      await tester.settle();

      expect(find.text('360 kcal per serving'), findsOneWidget);
    });

    testWidgets('a food changed on another device first is kept', (
      tester,
    ) async {
      final log = await openFromMenu(
        tester,
        'Your library',
        prepare: withLibrary,
      );
      final food = log.libraryFoods.single;

      await tester.tap(find.text('Usual porridge'));
      await tester.settle();
      // Meanwhile the web changes it.
      food['version'] = 2;
      await tester.enterText(find.widgetWithText(TextField, 'Energy'), '380');
      await tester.tap(find.text('Save'));
      await tester.settle();

      expect(
        find.text(
          "Changed on another device, so that change wasn't saved. "
          "This shows what's saved now.",
        ),
        findsOneWidget,
      );
      expect(food['kcal'], 350);
    });

    testWidgets('a food can be added', (tester) async {
      final log = await openFromMenu(
        tester,
        'Your library',
        prepare: withLibrary,
      );

      await tester.tap(find.text('Add a food'));
      await tester.settle();
      await tester.enterText(find.widgetWithText(TextField, 'Name'), 'Oats');
      await tester.enterText(find.widgetWithText(TextField, 'Energy'), '389');
      await tester.tap(find.text('Save'));
      await tester.settle();

      final sent =
          log.backend.sentTo('POST /api/v1/library/foods').single.body! as Json;
      expect(sent['name'], 'Oats');
      expect(sent['kcal'], 389);
      expect(find.text('Oats'), findsOneWidget);
    });

    testWidgets('a food needs a name and kcal', (tester) async {
      final log = await openFromMenu(
        tester,
        'Your library',
        prepare: withLibrary,
      );

      await tester.tap(find.text('Add a food'));
      await tester.settle();
      await tester.tap(find.text('Save'));
      await tester.pump();

      expect(find.text('Give it a name and its kcal.'), findsOneWidget);
      expect(log.backend.sentTo('POST /api/v1/library/foods'), isEmpty);
    });

    testWidgets('a food can be archived', (tester) async {
      final log = await openFromMenu(
        tester,
        'Your library',
        prepare: withLibrary,
      );
      final id = log.libraryFoods.single['id'];

      await tester.tap(find.text('Usual porridge'));
      await tester.settle();
      await tester.tap(find.widgetWithText(TextButton, 'Archive'));
      await tester.settle();
      expect(find.text('Archive Usual porridge?'), findsOneWidget);
      await tester.tap(find.widgetWithText(TextButton, 'Archive').last);
      await tester.settle();

      expect(
        log.backend.sentTo('DELETE /api/v1/library/foods/$id'),
        hasLength(1),
      );
      expect(find.text('Usual porridge'), findsNothing);
    });

    testWidgets('an activity can be added with its usual burn', (tester) async {
      final log = await openFromMenu(
        tester,
        'Your library',
        prepare: withLibrary,
      );
      await tester.tap(find.text('Activities'));
      await tester.settle();

      await tester.tap(find.text('Add an activity'));
      await tester.settle();
      await tester.enterText(
        find.widgetWithText(TextField, 'Name'),
        '18 holes, carrying',
      );
      await tester.enterText(find.widgetWithText(TextField, 'Type'), 'Golf');
      await tester.enterText(
        find.widgetWithText(TextField, 'Typical active energy'),
        '900',
      );
      await tester.tap(find.text('Save'));
      await tester.settle();

      final sent =
          log.backend.sentTo('POST /api/v1/library/activities').single.body!
              as Json;
      expect(sent, {
        'basis': 'PER_SESSION',
        'name': '18 holes, carrying',
        'type': 'golf',
        'typicalActiveKcal': 900,
      });
      expect(find.text('18 holes, carrying'), findsOneWidget);
    });

    testWidgets('a suggestion can be saved as a food and as a meal', (
      tester,
    ) async {
      final log = await openFromMenu(
        tester,
        'Your library',
        prepare: withLibrary,
      );
      await tester.tap(find.text('Suggestions'));
      await tester.settle();
      expect(find.text('Logged 6 times'), findsOneWidget);

      await tester.tap(find.widgetWithText(TextButton, 'Save'));
      await tester.settle();
      await tester.tap(find.widgetWithText(GradientButton, 'Save'));
      await tester.settle();
      final food =
          log.backend.sentTo('POST /api/v1/library/foods').single.body! as Json;
      expect(food['name'], 'Flat white');
      expect(food['kcal'], 120);
      expect(food['basis'], 'PER_PIECE');

      await tester.tap(find.text('Save as a meal'));
      await tester.settle();
      await tester.enterText(
        find.widgetWithText(TextField, 'Name'),
        'Weekend breakfast',
      );
      await tester.tap(find.widgetWithText(GradientButton, 'Save'));
      await tester.settle();
      final meal =
          log.backend.sentTo('POST /api/v1/library/meals').single.body! as Json;
      expect(meal['name'], 'Weekend breakfast');
      expect(meal['mealSlot'], 'BREAKFAST');
      expect(
        [
          for (final item in meal['items']! as List)
            (item as Json)['description'],
        ],
        ['Toast', 'Eggs'],
      );
    });
  });

  group('measurement types (FR-MEAS-01, FR-MEAS-04, FR-MEAS-05)', () {
    late Json waist;

    void withTypes(FakeLogBackend log) {
      waist = log.addMeasurementType('waist', 'Waist', 'cm');
    }

    testWidgets('shows each definition, and a suggested one is confirmed', (
      tester,
    ) async {
      final log = await openFromMenu(
        tester,
        'Measurements',
        prepare: withTypes,
      );
      expect(find.byType(MeasurementTypesScreen), findsOneWidget);
      expect(find.text('Waist (cm)'), findsOneWidget);
      expect(
        find.textContaining('Around the belly, just below the navel'),
        findsOneWidget,
      );
      expect(find.textContaining('Suggested.'), findsOneWidget);

      await tester.tap(find.widgetWithText(TextButton, 'Confirm'));
      await tester.settle();

      expect(
        log.backend
            .sentTo('PATCH /api/v1/measurement-types/${waist['id']}')
            .single
            .body,
        {'confirm': true},
      );
      expect(find.textContaining('Suggested.'), findsNothing);
      expect(find.text('Waist confirmed'), findsOneWidget);
    });

    testWidgets('editing a definition starts a new version', (tester) async {
      final log = await openFromMenu(
        tester,
        'Measurements',
        prepare: withTypes,
      );

      await tester.tap(find.widgetWithText(TextButton, 'Edit'));
      await tester.settle();
      await tester.enterText(
        find.widgetWithText(TextField, 'When'),
        'Morning, after the toilet',
      );
      await tester.tap(find.text('Save'));
      await tester.settle();

      final sent =
          log.backend
                  .sentTo('PATCH /api/v1/measurement-types/${waist['id']}')
                  .single
                  .body!
              as Json;
      expect(
        (sent['definition']! as Json)['timing'],
        'Morning, after the toilet',
      );
      expect(sent['equivalentToPrevious'], false);
      expect(find.text('Saved as version 2'), findsOneWidget);
      expect(find.text('Version 2'), findsOneWidget);

      await tester.tap(find.widgetWithText(TextButton, 'History'));
      await tester.settle();
      expect(find.text('Waist: versions'), findsOneWidget);
      expect(find.text('VERSION 2'), findsOneWidget);
      expect(find.text('VERSION 1'), findsOneWidget);
      expect(find.textContaining('Morning, after the toilet'), findsWidgets);
    });

    testWidgets('a type of your own can be added (FR-MEAS-01)', (tester) async {
      final log = await openFromMenu(
        tester,
        'Measurements',
        prepare: withTypes,
      );
      final sheet = find
          .descendant(
            of: find.byType(BottomSheet),
            matching: find.byType(Scrollable),
          )
          .first;
      Future<void> save() async {
        await tester.scrollUntilVisible(
          find.text('Add it'),
          200,
          scrollable: sheet,
        );
        await tester.pump();
        await tester.tap(find.text('Add it'));
        await tester.settle();
      }

      await tester.tap(find.text('Add a measurement type'));
      await tester.settle();
      await save();
      expect(
        find.text("Give it a name, and say what and where it's measured."),
        findsOneWidget,
      );

      await tester.drag(sheet, const Offset(0, 2000));
      await tester.settle();
      await tester.enterText(
        find.widgetWithText(TextField, 'Name'),
        'Calf (left)',
      );
      await tester.enterText(find.widgetWithText(TextField, 'Unit'), 'cm');
      await tester.enterText(
        find.widgetWithText(TextField, 'Other words for it'),
        'calf, lower leg',
      );
      await tester.enterText(
        find.widgetWithText(TextField, 'What and where'),
        'Widest part of the left calf',
      );
      await save();

      expect(log.createdTypes.single, {
        'key': 'calf_left',
        'label': 'Calf (left)',
        'unit': 'cm',
        'valueKind': 'NUMBER',
        'aliases': ['calf', 'lower leg'],
        'definition': {
          'what': 'Widest part of the left calf',
          'how': '',
          'timing': '',
          'equipment': '',
        },
      });
      expect(find.text('Calf (left) added'), findsOneWidget);
      expect(find.text('Calf (left) (cm)'), findsOneWidget);
    });

    testWidgets('a type can be archived, then brought back', (tester) async {
      final log = await openFromMenu(
        tester,
        'Measurements',
        prepare: withTypes,
      );
      await tester.tap(find.widgetWithText(TextButton, 'Archive'));
      await tester.settle();
      expect(
        log.backend
            .sentTo('PATCH /api/v1/measurement-types/${waist['id']}')
            .single
            .body,
        {'archived': true},
      );
      expect(find.text('Waist archived. Its values are kept.'), findsOneWidget);
      expect(find.text('Waist (cm)'), findsNothing);
      expect(find.text('ARCHIVED'), findsOneWidget);

      await tester.tap(find.text('Bring back'));
      await tester.settle();
      expect(
        log.backend
            .sentTo('PATCH /api/v1/measurement-types/${waist['id']}')
            .last
            .body,
        {'archived': false},
      );
      expect(find.text('Waist (cm)'), findsOneWidget);
      expect(find.text('ARCHIVED'), findsNothing);
    });
  });
}
