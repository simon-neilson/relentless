import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/log/day_timeline.dart';
import 'package:relentless/features/log/entry_class.dart';
import 'package:relentless/features/log/processed_card.dart';
import 'package:relentless/features/stats/body_units.dart';
import 'package:relentless/features/train/weight_units.dart';
import 'package:relentless/l10n/app_localizations.dart';
import 'package:relentless/theme/app_theme.dart';
import 'package:relentless/ui/screen_background.dart';
import 'package:relentless/ui/session_icons.dart';

import '../../helpers/goldens.dart';

// Made-up entries: no real figures.
Entry _food(
  String description, {
  num kcal = 300,
  EntryFoodMealSlot? slot,
  num? alcohol,
  String? time,
  EntryProvenance provenance = EntryProvenance.estimated,
  EntrySource source = EntrySource.chat,
}) => Entry(
  assumptions: const [],
  createdAt: DateTime.utc(2026),
  deleted: false,
  excluded: false,
  occurredOn: '',
  id: description,
  kind: EntryKind.food,
  description: description,
  time: time,
  provenance: provenance,
  source: source,
  food: EntryFood(kcal: kcal, mealSlot: slot, alcoholStd: alcohol),
);

// Made-up categories: the server says which entries are sessions.
const _moving = ActivityViewSession(
  category: 'moving',
  categoryName: 'Moving',
  type: 'lift',
  typeName: 'Lift',
  icon: 'dumbbell',
  burnsEnergy: true,
  exercise: true,
);

const _still = ActivityViewSession(
  category: 'focus',
  categoryName: 'Focus',
  type: 'practice',
  typeName: 'Practice',
  icon: 'brain',
  burnsEnergy: false,
  exercise: false,
);

Entry _activity(
  String description, {
  String? type,
  num? kcal,
  int? steps,
  num? minutes,
  String? time,
  ActivityViewSession? session,
  EntryProvenance provenance = EntryProvenance.precise,
  EntrySource source = EntrySource.chat,
}) => Entry(
  assumptions: const [],
  createdAt: DateTime.utc(2026),
  deleted: false,
  excluded: false,
  occurredOn: '',
  id: description,
  kind: EntryKind.activity,
  description: description,
  time: time,
  provenance: provenance,
  source: source,
  activity: EntryActivity(
    type: type ?? '',
    activeKcal: kcal,
    steps: steps,
    durationMin: minutes,
    session: session,
  ),
);

Entry _measurement(
  String description,
  String type, {
  num? value,
  String? text,
}) => Entry(
  assumptions: const [],
  createdAt: DateTime.utc(2026),
  deleted: false,
  excluded: false,
  occurredOn: '',
  id: description,
  kind: EntryKind.measurement,
  description: description,
  source: EntrySource.chat,
  measurement: EntryMeasurement(
    definitionVersion: 0,
    label: '',
    valueKind: EntryMeasurementValueKind.number,
    typeKey: type,
    value: value,
    text: text,
    unit: value == null ? '' : 'kg',
  ),
);

final _day = [
  _food(
    'Oats with berries',
    kcal: 420,
    slot: EntryFoodMealSlot.breakfast,
    time: '07:30:00',
  ),
  _food(
    'Flat white',
    kcal: 120,
    slot: EntryFoodMealSlot.drink,
    time: '09:10:00',
  ),
  _activity(
    'Push day',
    type: 'gym',
    kcal: 310,
    minutes: 62,
    time: '10:00:00',
    session: _moving,
  ),
  _food('Apple', kcal: 95, slot: EntryFoodMealSlot.snack, time: '15:00:00'),
  _activity(
    'Run',
    type: 'running',
    kcal: 280,
    minutes: 30,
    time: '17:30:00',
    session: _moving,
  ),
  _food('Glass of red', kcal: 125, alcohol: 1.5, time: '19:30:00'),
  _measurement('Weight', 'weight', value: 80),
  _activity('Steps', type: 'steps', steps: 9000),
  _food(
    'Backfilled estimate',
    kcal: 1900,
    provenance: EntryProvenance.reconstructed,
    source: EntrySource.backfill,
  ),
  _activity(
    'Scales practice',
    type: 'practising',
    minutes: 45,
    time: '20:00:00',
    session: _still,
  ),
];

Widget _app(Widget child) => ProviderScope(
  overrides: [bodyWeightUnitProvider.overrideWithValue(WeightUnit.kg)],
  child: MaterialApp(
    debugShowCheckedModeBanner: false,
    theme: AppTheme.dark(),
    localizationsDelegates: AppLocalizations.localizationsDelegates,
    supportedLocales: AppLocalizations.supportedLocales,
    home: Scaffold(
      body: ScreenBackground(
        child: SafeArea(
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(20),
            child: child,
          ),
        ),
      ),
    ),
  ),
);

void main() {
  group('entry classes (NFR-UX-09)', () {
    test('food is calories in, activity out, the rest other', () {
      expect(entryClassOf(_day[0]), EntryClass.caloriesIn);
      expect(entryClassOf(_day[2]), EntryClass.caloriesOut);
      expect(entryClassOf(_day[6]), EntryClass.other);
    });

    test('a session that burns no energy is neutral (FR-TRN-41)', () {
      expect(entryClassOf(_day[9]), EntryClass.other);
      expect(energyClassOf(_day[9]), EntryClass.other);
      expect(entryIconOf(_day[9]), sessionIcon('brain'));
      // Its category's icon, whatever its word, and a neutral one when the
      // app doesn't know the key.
      expect(entryIconOf(_day[4]), sessionIcon('dumbbell'));
      expect(sessionIcon('no-such-icon'), isNotNull);
    });

    test('reconstructed and back-filled entries are estimated', () {
      expect(entryClassOf(_day[8]), EntryClass.estimated);
      expect(
        entryClassOf(
          _activity('Usual day', steps: 8000, source: EntrySource.estimate),
        ),
        EntryClass.estimated,
      );
      // An AI-estimated portion from a chat log is still a real log.
      expect(entryClassOf(_food('Toast')), EntryClass.caloriesIn);
      expect(energyClassOf(_day[8]), EntryClass.caloriesIn);
    });

    test('each entry has a kind for its icon', () {
      expect(entryKindOf(_day[0]), EntryKindOf.meal);
      expect(entryKindOf(_day[1]), EntryKindOf.drink);
      expect(entryKindOf(_day[3]), EntryKindOf.snack);
      expect(entryKindOf(_day[5]), EntryKindOf.alcohol);
      expect(entryKindOf(_day[2]), EntryKindOf.session);
      expect(entryKindOf(_day[4]), EntryKindOf.session);
      expect(entryKindOf(_day[7]), EntryKindOf.steps);
      expect(
        entryKindOf(_activity('Gardening', type: 'gardening', minutes: 40)),
        EntryKindOf.activity,
      );
      expect(
        entryKindOf(_activity('Walk', type: 'WALKING', minutes: 40)),
        EntryKindOf.activity,
      );
      expect(entryKindOf(_day[6]), EntryKindOf.weight);
      expect(
        entryKindOf(_measurement('Waist', 'waist', value: 90)),
        EntryKindOf.waist,
      );
      expect(
        entryKindOf(_measurement('Note', 'note', text: 'Slept badly')),
        EntryKindOf.note,
      );
    });
  });

  group('the day timeline', () {
    testWidgets('screen readers hear each entry\'s class and kind', (
      tester,
    ) async {
      await tester.pumpWidget(_app(DayTimeline(entries: _day, onEdit: (_) {})));
      expect(
        find.bySemanticsLabel(RegExp('Calories in, snack')),
        findsOneWidget,
      );
      expect(
        find.bySemanticsLabel(RegExp('Calories out, Moving')),
        findsNWidgets(2),
      );
      expect(find.bySemanticsLabel(RegExp('Other, Focus')), findsOneWidget);
      expect(find.text('45 min'), findsOneWidget);
      expect(find.bySemanticsLabel(RegExp('Estimated, food')), findsOneWidget);
      expect(find.bySemanticsLabel(RegExp('Other, weight')), findsOneWidget);
    });

    testWidgets('filters to one class, with counts', (tester) async {
      await tester.pumpWidget(_app(DayTimeline(entries: _day, onEdit: (_) {})));
      expect(find.text('All 10'), findsOneWidget);
      expect(find.text('In 4'), findsOneWidget);
      expect(find.text('Out 3'), findsOneWidget);
      expect(find.text('Estimated 1'), findsOneWidget);
      expect(find.text('Other 2'), findsOneWidget);

      await tester.tap(find.text('Out 3'));
      await tester.pumpAndSettle();
      expect(find.text('Push day'), findsOneWidget);
      expect(find.text('Apple'), findsNothing);

      // Tapping it again shows everything.
      await tester.tap(find.text('Out 3'));
      await tester.pumpAndSettle();
      expect(find.text('Apple'), findsOneWidget);
    });

    testWidgets('groups by class, each with its total', (tester) async {
      await tester.pumpWidget(_app(DayTimeline(entries: _day, onEdit: (_) {})));
      await tester.tap(find.byTooltip('Group by class'));
      await tester.pumpAndSettle();
      expect(find.text('760 kcal in'), findsOneWidget);
      expect(find.text('590 kcal out'), findsOneWidget);
      expect(find.text('1 estimated · 1,900 kcal in'), findsOneWidget);
      expect(find.text('2 entries'), findsOneWidget);
      final inTop = tester.getTopLeft(find.text('Glass of red')).dy;
      final outTop = tester.getTopLeft(find.text('Push day')).dy;
      expect(inTop, lessThan(outTop));
    });
  });

  testWidgets('a processed message shows the kinds it saved', (tester) async {
    await tester.pumpWidget(
      _app(
        ProcessedCard(
          text: 'oats and a flat white, then push day',
          status: ProcessedStatus.saved,
          summary: '540 kcal · 310 kcal burned',
          entries: [_day[0], _day[1], _day[2]],
          notes: const [],
        ),
      ),
    );
    expect(find.bySemanticsLabel(RegExp('Calories in, food')), findsOneWidget);
    expect(find.bySemanticsLabel(RegExp('Calories in, drink')), findsOneWidget);
    expect(
      find.bySemanticsLabel(RegExp('Calories out, Moving')),
      findsOneWidget,
    );
  });

  testWidgets('preview: entry classes', skip: skipGoldens, (tester) async {
    tester.view.physicalSize = const Size(786, 2200);
    tester.view.devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      _app(
        Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            ProcessedCard(
              text: 'oats and a flat white, then push day',
              status: ProcessedStatus.saved,
              summary: '540 kcal · 310 kcal burned',
              entries: [_day[0], _day[1], _day[2]],
              notes: const [],
            ),
            const SizedBox(height: 16),
            DayTimeline(entries: _day, onEdit: (_) {}),
          ],
        ),
      ),
    );
    await expectLater(
      find.byType(MaterialApp),
      matchesGoldenFile('../../goldens/images/entry_classes.png'),
    );

    await tester.tap(find.byTooltip('Group by class'));
    await tester.pumpAndSettle();
    await expectLater(
      find.byType(MaterialApp),
      matchesGoldenFile('../../goldens/images/entry_classes_grouped.png'),
    );
  });
}
