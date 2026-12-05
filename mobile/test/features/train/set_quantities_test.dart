import 'package:clock/clock.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/train/overview_math.dart';
import 'package:relentless/features/train/quantity_controls.dart';
import 'package:relentless/features/train/rest_alerts.dart';
import 'package:relentless/features/train/set_quantities.dart';
import 'package:relentless/features/train/set_timer_notice.dart';
import 'package:relentless/features/train/train_features.dart';
import 'package:relentless/l10n/app_localizations.dart';
import 'package:relentless/theme/app_theme.dart';
import 'package:relentless/ui/screen_background.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_rest_alerts.dart';
import '../../helpers/fake_set_timer_notice.dart';
import '../../helpers/fake_training.dart';
import '../../helpers/goldens.dart';

// Made-up exercises and figures (FR-TRN-40).

/// The session with its first exercise recording [records] instead of
/// weight and reps, and nothing logged or suggested for it yet.
Map<String, Object?> _recording(List<String> records, {String? unit}) {
  final view = pushWeek3();
  final first = (view['exercises']! as List).first as Map<String, Object?>;
  first
    ..['records'] = records
    ..['unit'] = unit
    ..['setsDone'] = 0
    ..['volume'] = 0;
  for (final set in (first['sets']! as List).cast<Map<String, Object?>>()) {
    set
      ..['id'] = null
      ..['done'] = false
      ..['loadEntered'] = null
      ..['loadCounted'] = null
      ..['reps'] = null
      ..['suggestion'] = null
      ..['last'] = null
      ..['volumeChange'] = null;
  }
  first['lastTime'] = <Object?>[];
  return view;
}

Widget _app(Widget child) => ProviderScope(
  overrides: [setTimerNoticeProvider.overrideWithValue(FakeSetTimerNotice())],
  child: MaterialApp(
    debugShowCheckedModeBanner: false,
    theme: AppTheme.dark(),
    localizationsDelegates: AppLocalizations.localizationsDelegates,
    supportedLocales: AppLocalizations.supportedLocales,
    home: Scaffold(
      body: ScreenBackground(
        child: SafeArea(
          child: Padding(padding: const EdgeInsets.all(20), child: child),
        ),
      ),
    ),
  ),
);

void main() {
  setUp(() => TrainFeatures.quantities = true);
  tearDown(() => TrainFeatures.quantities = true);

  group('what a set records (FR-TRN-40)', () {
    test('weight and reps unless the exercise says otherwise', () {
      expect(quantitiesOf(null), {SetQuantity.weight, SetQuantity.reps});
      expect(
        quantitiesOf(
          const ExerciseView(
            equipment: ExerciseViewEquipment.machine,
            exerciseId: '',
            id: '',
            lastTime: [],
            muscles: [],
            name: '',
            notes: '',
            ord: 0,
            pace: Pace(last: 0, today: 0),
            plannedSets: 0,
            repMax: 0,
            repMin: 0,
            restAfter: false,
            restSeconds: 0,
            sets: [],
            setsDone: 0,
            supersetWithNext: false,
            swapped: false,
            unplanned: false,
            volume: 0,
            warmupSets: 0,
            weightRule: ExerciseViewWeightRule.asShown,
            weightStep: 0,
            weightStepLearned: false,
            weightUnit: ExerciseViewWeightUnit.kg,
            records: [
              ExerciseViewRecordsItem.time,
              ExerciseViewRecordsItem.distance,
            ],
          ),
        ),
        {SetQuantity.time, SetQuantity.distance},
      );
      // While the switch is off, every exercise is weight and reps.
      TrainFeatures.quantities = false;
      expect(
        quantitiesOf(
          const ExerciseView(
            equipment: ExerciseViewEquipment.machine,
            exerciseId: '',
            id: '',
            lastTime: [],
            muscles: [],
            name: '',
            notes: '',
            ord: 0,
            pace: Pace(last: 0, today: 0),
            plannedSets: 0,
            repMax: 0,
            repMin: 0,
            restAfter: false,
            restSeconds: 0,
            sets: [],
            setsDone: 0,
            supersetWithNext: false,
            swapped: false,
            unplanned: false,
            volume: 0,
            warmupSets: 0,
            weightRule: ExerciseViewWeightRule.asShown,
            weightStep: 0,
            weightStepLearned: false,
            weightUnit: ExerciseViewWeightUnit.kg,
            records: [ExerciseViewRecordsItem.time],
          ),
        ),
        {SetQuantity.weight, SetQuantity.reps},
      );
    });

    test('a set reads as its figures', () async {
      final l10n = await AppLocalizations.delegate.load(const Locale('en'));
      expect(
        setSummary(
          l10n,
          {SetQuantity.weight, SetQuantity.reps},
          load: 60,
          reps: 8,
        ),
        '60 × 8',
      );
      expect(setSummary(l10n, {SetQuantity.time}, seconds: 45), '0:45');
      expect(
        setSummary(
          l10n,
          {SetQuantity.time, SetQuantity.distance},
          seconds: 95,
          meters: 400,
        ),
        '400 m · 1:35',
      );
      expect(setSummary(l10n, {SetQuantity.count}, count: 12), '12');
      expect(
        setSummary(l10n, {SetQuantity.number}, value: 7, unit: 'points'),
        '7 points',
      );
      expect(setSummary(l10n, {SetQuantity.done}), 'Done');
    });

    test('a timed set counts as a set but adds no volume', () {
      final view = OverviewMath.logSet(
        _recording(['TIME']),
        entryId: 'entry-0',
        setNo: 1,
        setId: 'timed',
        seconds: 45,
        kind: 'WORKING',
        at: DateTime.utc(2026, 11, 29, 7, 30),
      );
      final first = (view['exercises']! as List).first as Map;
      final set = (first['sets']! as List).first as Map;
      expect(set['durationSeconds'], 45);
      expect(set['loadEntered'], isNull);
      expect(set['volumeChange'], isNull);
      expect(first['setsDone'], 1);
      expect(first['volume'], 0);
    });
  });

  testWidgets('a timed exercise is logged with its time alone', (tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()..serveTraining(workout: _recording(['TIME']));
    await tester.pumpApp(
      backend: backend,
      overrides: [
        restAlertsProvider.overrideWithValue(FakeRestAlerts()),
        clockProvider.overrideWithValue(clock.now),
      ],
    );
    await tester.skipSplash();
    await tester.tap(find.text('Workout').last);
    await tester.settle();
    await tester.tap(find.text('Start Push'));
    await tester.settle();

    // No weight or reps, and nothing to log until the time is set.
    expect(find.bySemanticsLabel('Increase reps'), findsNothing);
    expect(find.text('Counting up'), findsOneWidget);
    await tester.tap(find.text('Complete set 1'));
    await tester.pump();
    expect(backend.requests.where((r) => r.key.endsWith('/sets')), isEmpty);

    await tester.tap(find.text('Counting up'));
    await tester.settle();
    await tester.enterText(find.byType(TextField), '45');
    await tester.tap(find.text('Use'));
    await tester.settle();
    expect(find.text('0:45'), findsOneWidget);

    await tester.tap(find.text('Complete set 1'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));
    final sent =
        backend.requests
                .where((r) => r.key == 'POST /api/v1/workouts/$workoutId/sets')
                .single
                .body!
            as Map;
    expect(sent['durationSeconds'], 45);
    expect(sent.containsKey('loadEntered'), isFalse);
    expect(sent.containsKey('reps'), isFalse);
    await tester.pump(const Duration(seconds: 200));
  });

  testWidgets('a timed set keeps time on the clock and can be finished '
      'from the notification bar (FR-TRN-42)', (tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()..serveTraining(workout: _recording(['TIME']));
    final notice = FakeSetTimerNotice();
    var now = DateTime.utc(2026, 11, 29, 7, 20);
    await tester.pumpApp(
      backend: backend,
      setTimer: notice,
      overrides: [
        restAlertsProvider.overrideWithValue(FakeRestAlerts()),
        clockProvider.overrideWithValue(() => now),
      ],
    );
    await tester.skipSplash();
    await tester.tap(find.text('Workout').last);
    await tester.settle();
    await tester.tap(find.text('Start Push'));
    await tester.settle();

    await tester.tap(find.byTooltip('Start the timer'));
    await tester.pump();
    expect(notice.shown.last.since, now);
    expect(notice.shown.last.title, isNotEmpty);

    // The phone slept for 75 seconds: one tick catches up on the clock.
    now = now.add(const Duration(seconds: 75));
    await tester.pump(const Duration(seconds: 1));
    expect(find.text('1:15'), findsOneWidget);

    notice.press(SetTimerAction.pause);
    await tester.pump();
    expect(notice.shown.last.since, isNull);
    expect(notice.shown.last.seconds, 75);
    now = now.add(const Duration(seconds: 30));
    await tester.pump(const Duration(seconds: 1));
    expect(find.text('1:15'), findsOneWidget);

    notice.press(SetTimerAction.finish);
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));
    final sent =
        backend.requests
                .where((r) => r.key == 'POST /api/v1/workouts/$workoutId/sets')
                .single
                .body!
            as Map;
    expect(sent['durationSeconds'], 75);
    expect(notice.cleared, greaterThan(0));
    await tester.pump(const Duration(seconds: 200));
  });

  testWidgets('preview: set quantity controls', skip: skipGoldens, (
    tester,
  ) async {
    tester.view.physicalSize = const Size(786, 720);
    tester.view.devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      _app(
        Column(
          children: [
            QuantityControls(
              quantities: const {
                SetQuantity.time,
                SetQuantity.distance,
                SetQuantity.count,
                SetQuantity.number,
              },
              seconds: 95,
              meters: 400,
              count: 12,
              value: 7.5,
              unit: 'points',
              onSeconds: (_) {},
              onMeters: (_) {},
              onCount: (_) {},
              onValue: (_) {},
            ),
            const SizedBox(height: 16),
            SetTimerField(seconds: 20, targetSeconds: 60, onChanged: (_) {}),
          ],
        ),
      ),
    );
    await expectLater(
      find.byType(MaterialApp),
      matchesGoldenFile('../../goldens/images/train_set_quantities.png'),
    );
  });
}
