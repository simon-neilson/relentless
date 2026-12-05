import 'dart:async';
import 'dart:io';

import 'package:clock/clock.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/core/sync/change_check.dart';
import 'package:relentless/core/device_store.dart';
import 'package:relentless/features/reminders/notification_actions.dart';
import 'package:relentless/features/train/live_session_screen.dart';
import 'package:relentless/features/train/rest_pill.dart';
import 'package:relentless/features/train/rest_alerts.dart';
import 'package:relentless/features/train/rest_buzz.dart';
import 'package:relentless/features/train/session_notice.dart';
import 'package:relentless/theme/tokens.g.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_rest_alerts.dart';
import '../../helpers/fake_training.dart';
import '../coaching/coach_fixtures.dart';

void main() {
  Future<(FakeBackend, FakeRestAlerts)> openLiveSession(
    WidgetTester tester, {
    bool reports = false,
  }) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()..serveTraining();
    // Train loads the block grid as it opens.
    if (reports) backend.serveReports();
    final alerts = FakeRestAlerts();
    await tester.pumpApp(
      backend: backend,
      overrides: [
        restAlertsProvider.overrideWithValue(alerts),
        // Fake time, so the rest timer counts down as the test pumps.
        clockProvider.overrideWithValue(clock.now),
      ],
    );
    await tester.skipSplash();
    await tester.tap(find.text('Workout').last);
    await tester.settle();
    return (backend, alerts);
  }

  testWidgets(
    'the Train tab offers the next session with its volume to beat (FR-TRN-07)',
    (tester) async {
      await openLiveSession(tester);

      expect(find.text('Push · Week 3'), findsOneWidget);
      expect(find.text('Block 4 · 5 exercises · 18 sets'), findsOneWidget);
      expect(find.text('5,202 kg'), findsOneWidget);
      expect(find.text('Start Push'), findsOneWidget);
    },
  );

  testWidgets(
    'the live overview shows every set beside last week, with pace (FR-TRN-08, FR-TRN-11)',
    (tester) async {
      final (backend, alerts) = await openLiveSession(tester);
      await tester.tap(find.text('Start Push'));
      await tester.settle();

      expect(find.byType(LiveSessionScreen), findsOneWidget);
      expect(alerts.awake, isTrue);
      expect(find.text('Push · Week 3'), findsOneWidget);
      expect(find.text('1,403'), findsOneWidget);
      expect(find.text('/ 5,202 kg last Push'), findsOneWidget);
      expect(find.text('2 of 18 sets'), findsOneWidget);
      expect(find.text('+15.3%'), findsOneWidget);
      expect(
        find.text('ahead of last Push for the same sets (1,217 kg)'),
        findsOneWidget,
      );
      expect(
        find.bySemanticsLabel('Unilateral Bench Machine, 2 of 4 sets done'),
        findsOneWidget,
      );
      expect(find.text('98.2 × 7'), findsWidgets);
      expect(find.text('98.2 × 8'), findsOneWidget);
      expect(find.text('+98'), findsOneWidget);
      // Set 2 beat last week, so set 3's target follows it, not last week.
      expect(find.text('Now · target 88.2 × 7'), findsOneWidget);
      // The steppers start at the suggestion: 88.2 kg, 7 reps.
      expect(find.text('88.2'), findsOneWidget);
      expect(find.text('kg · as shown'), findsOneWidget);
      expect(find.text('Up next · Incline smith press'), findsOneWidget);
      expect(
        find.text('Last week: 40 × 11 · 40 × 7 · 35 × 6 · 30 × 8'),
        findsOneWidget,
      );
      expect(find.text('Complete set 3'), findsOneWidget);
      // Set 4 is still to do, so set 3 isn't the last (FR-TRN-30).
      expect(find.textContaining('beat last time'), findsNothing);

      // Every stepper button is at least 44 × 44 (DESIGN.md §3).
      final plus = find.bySemanticsLabel('Increase weight by 10 kg');
      expect(tester.getSize(plus).width, greaterThanOrEqualTo(44));
      expect(tester.getSize(plus).height, greaterThanOrEqualTo(44));

      // Up a step, and a rep fewer.
      await tester.tap(plus);
      await tester.tap(find.bySemanticsLabel('Decrease reps'));
      await tester.pump();
      expect(find.text('98.2'), findsOneWidget);
      expect(find.text('6'), findsOneWidget);
      expect(
        backend.requests.where(
          (r) =>
              r.key.startsWith('POST /api/v1/workouts/') &&
              !r.key.startsWith('POST /api/v1/workouts/burns'),
        ),
        isEmpty,
      );
    },
  );

  testWidgets(
    'completing a set starts the rest timer, and its end shows Rest over (FR-TRN-10)',
    (tester) async {
      final (backend, alerts) = await openLiveSession(tester);
      await tester.tap(find.text('Start Push'));
      await tester.settle();

      await tester.tap(find.text('Complete set 3'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));

      final sent = backend.requests
          .where((r) => r.key == 'POST /api/v1/workouts/$workoutId/sets')
          .single;
      expect((sent.body! as Map)['loadEntered'], 88.2);
      expect((sent.body! as Map)['reps'], 7);
      expect((sent.body! as Map)['restSecondsActual'], 120);
      expect(find.text('2,020'), findsOneWidget);
      expect(find.text('3 of 18 sets'), findsOneWidget);
      expect(find.text('Complete set 4'), findsOneWidget);
      expect(find.text('Now · target 88.2 × 7'), findsOneWidget);
      // Set 4 is the last: 2,163.2 − 2,020.4 = 142.8 kg to pass last time,
      // so 2 reps at 88.2 (FR-TRN-30).
      expect(find.text('2 reps beat last time (2,163 kg)'), findsOneWidget);
      // The rest counts down from set 3's 2:00, with the lock-screen
      // notification booked for the end. Set 4's rest follows set 3's.
      expect(find.text('2:00'), findsNWidgets(2));
      expect(alerts.scheduled.single.$2, 'Relentless · Rest done');
      expect(
        alerts.scheduled.single.$3,
        'Set 4 · 88.2 kg × 7 · Unilateral Bench Machine',
      );

      await tester.pump(const Duration(seconds: 42));
      expect(find.text('1:18'), findsOneWidget);
      await tester.pump(const Duration(seconds: 79));
      await tester.pump();
      expect(find.text('REST OVER'), findsOneWidget);
      expect(find.text('Unilateral Bench Machine · Set 4'), findsOneWidget);
      // Large, over the session's own line for the set (and set 3, done
      // at the same).
      expect(find.text('88.2 × 7'), findsNWidgets(3));
      expect(find.text('Beat it: last week 68.2 × 7'), findsOneWidget);
      expect(alerts.finishedCount, 1);
      // With the default buzz, in the notification and with the app open.
      expect(alerts.scheduledBuzz.single, RestBuzz.twin);
      expect(alerts.finishedBuzz.single, RestBuzz.twin);

      await tester.tap(find.text('Start the next set'));
      await tester.pump();
      expect(find.text('REST OVER'), findsNothing);
    },
  );

  testWidgets(
    'each set has its own rest, and changing the timer changes it (FR-TRN-27)',
    (tester) async {
      final (backend, _) = await openLiveSession(tester);
      await tester.tap(find.text('Start Push'));
      await tester.settle();

      // Set 3 starts at the rest of the set before it, and moves by 15 s.
      expect(find.text('Rest after this set'), findsOneWidget);
      expect(find.text('2:00'), findsOneWidget);
      await tester.tap(find.byTooltip('More rest'));
      await tester.pump();
      expect(find.text('2:15'), findsOneWidget);

      await tester.tap(find.text('Complete set 3'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      final sent =
          backend.sentTo('POST /api/v1/workouts/$workoutId/sets').single.body!
              as Map;
      expect(sent['restSecondsActual'], 135);
      // The timer runs for it, and set 4 follows it.
      expect(find.text('2:15'), findsNWidgets(2));

      // +15 s twice on the timer makes set 3's rest 2:45, sent as it changes.
      final setId = sent['id']! as String;
      final patches = <Object?>[];
      backend.handlers['PATCH /api/v1/sets/$setId'] = (request) {
        patches.add((request.body! as Map)['restSecondsActual']);
        return FakeBackend.json(200, const <String, Object?>{});
      };
      await tester.tap(find.byType(RestPill));
      await tester.pumpAndSettle(const Duration(milliseconds: 100));
      await tester.tap(find.text('+15 s'));
      await tester.tap(find.text('+15 s'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      expect(patches.last, 165);
      expect(patches.length, lessThanOrEqualTo(2));
      await tester.tap(find.text('Skip'));
      await tester.pumpAndSettle(const Duration(milliseconds: 100));
      // Set 4, open now, follows set 3's new rest.
      expect(find.text('2:45'), findsOneWidget);
    },
  );

  testWidgets(
    'with its Rest tick off, a set goes straight on and records no rest (FR-TRN-10)',
    (tester) async {
      final (backend, alerts) = await openLiveSession(tester);
      await tester.tap(find.text('Start Push'));
      await tester.settle();

      await tester.tap(find.byKey(const ValueKey('trainRestTick')));
      await tester.pump();
      // Off, the length stays but can't be changed.
      expect(find.text('2:00'), findsOneWidget);
      expect(
        tester
            .widget<IconButton>(
              find.widgetWithIcon(IconButton, LucideIcons.plus).last,
            )
            .onPressed,
        isNull,
      );

      await tester.tap(find.text('Complete set 3'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      final sent =
          backend.sentTo('POST /api/v1/workouts/$workoutId/sets').single.body!
              as Map;
      expect(sent['restOff'], isTrue);
      expect(sent.containsKey('restSecondsActual'), isFalse);
      // No timer: set 4 is open straight away, its tick off too.
      expect(alerts.scheduled, isEmpty);
      // Only set 4's own rest shows, no countdown.
      expect(find.text('2:00'), findsOneWidget);
      expect(find.text('Complete set 4'), findsOneWidget);
      expect(
        tester
            .widget<Checkbox>(
              find.descendant(
                of: find.byKey(const ValueKey('trainRestTick')),
                matching: find.byType(Checkbox),
              ),
            )
            .value,
        isFalse,
      );
    },
  );

  testWidgets(
    'a finished set can be corrected without restarting the rest (FR-TRN-08)',
    (tester) async {
      final (backend, alerts) = await openLiveSession(tester);
      await tester.tap(find.text('Start Push'));
      await tester.settle();

      // Set 1 was logged as 98.2 × 8: open it, take a rep off and save.
      await tester.tap(find.text('98.2 × 8'));
      await tester.pump();
      expect(find.text('Save set 1'), findsOneWidget);
      expect(find.text('Do again'), findsOneWidget);
      await tester.tap(find.bySemanticsLabel('Decrease reps'));
      await tester.pump();
      await tester.tap(find.text('Save set 1'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));

      final patch = backend
          .sentTo('PATCH /api/v1/sets/${benchSetId(1)}')
          .single;
      expect((patch.body! as Map)['loadEntered'], 98.2);
      expect((patch.body! as Map)['reps'], 7);
      // Changed in place: not logged again, no rest timer, still 2 sets done,
      // and back to the set you were up to.
      expect(backend.sentTo('POST /api/v1/workouts/$workoutId/sets'), isEmpty);
      expect(alerts.scheduled, isEmpty);
      expect(find.text('2 of 18 sets'), findsOneWidget);
      expect(find.text('98.2 × 7'), findsWidgets);
      expect(find.text('Complete set 3'), findsOneWidget);
      expect(find.text('Set saved'), findsOneWidget);
    },
  );

  testWidgets('Do again adds a set like the one open, ready to log (FR-TRN-12)', (
    tester,
  ) async {
    final (backend, _) = await openLiveSession(tester);
    backend
        .handlers['PATCH /api/v1/workouts/$workoutId/exercises/${pushEntryId(0)}'] = (
      _,
    ) => FakeBackend.json(200, const <String, Object?>{});
    await tester.tap(find.text('Start Push'));
    await tester.settle();

    await tester.tap(find.text('88.2 × 7'));
    await tester.pump();
    await tester.tap(find.text('Do again'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));

    expect(find.text('Complete set 5'), findsOneWidget);
    expect(find.text('88.2'), findsOneWidget);
    expect(find.text('2 of 19 sets'), findsOneWidget);
    expect(
      (backend
              .sentTo(
                'PATCH /api/v1/workouts/$workoutId/exercises/${pushEntryId(0)}',
              )
              .single
              .body!
          as Map)['plannedSets'],
      5,
    );
  });

  testWidgets(
    'Previous and Next step through every set, across exercises (FR-TRN-08)',
    (tester) async {
      await openLiveSession(tester);
      await tester.tap(find.text('Start Push'));
      await tester.settle();
      // The steps sit at the foot of the card: scrolled to, then tapped.
      Future<void> tapStep(String key) async {
        await tester.ensureVisible(find.byKey(ValueKey(key)));
        await tester.pump();
        await tester.tap(find.byKey(ValueKey(key)));
      }

      // On set 3: Previous opens set 2, which is done, to correct.
      await tapStep('trainPreviousSet');
      await tester.pump();
      expect(find.text('Save set 2'), findsOneWidget);
      // On from set 4 goes to the next exercise.
      await tapStep('trainNextSet');
      await tester.pump();
      await tapStep('trainNextSet');
      await tester.pump();
      expect(find.text('Complete set 4'), findsOneWidget);
      await tapStep('trainNextSet');
      await tester.pump();
      expect(find.text('Up next · Incline smith press'), findsNothing);
      expect(find.text('Complete set 1'), findsOneWidget);
      // And back again lands on the last set of the exercise before.
      await tapStep('trainPreviousSet');
      await tester.pump();
      expect(find.text('Complete set 4'), findsOneWidget);
      expect(find.text('Up next · Incline smith press'), findsOneWidget);
    },
  );

  testWidgets(
    'sets still to do keep changes made ahead, as you move about (FR-TRN-08)',
    (tester) async {
      final (backend, _) = await openLiveSession(tester);
      await tester.tap(find.text('Start Push'));
      await tester.settle();
      Future<void> step(String key) async {
        await tester.tap(find.byKey(ValueKey(key)));
        await tester.pump();
      }

      // Set 3 up a step and a rep fewer; set 4 follows it.
      await tester.tap(find.bySemanticsLabel('Increase weight by 10 kg'));
      await tester.tap(find.bySemanticsLabel('Decrease reps'));
      await tester.pump();
      expect(find.text('98.2'), findsOneWidget);
      await step('trainNextSet');
      expect(find.text('Complete set 4'), findsOneWidget);
      expect(find.text('Now · target 98.2 × 6'), findsOneWidget);

      // Set 4 a rep more of its own, then off to the next exercise and back.
      await tester.tap(find.bySemanticsLabel('Increase reps'));
      await tester.pump();
      await step('trainNextSet');
      expect(find.text('Complete set 1'), findsOneWidget);
      await step('trainPreviousSet');
      expect(find.text('Complete set 4'), findsOneWidget);
      expect(find.text('98.2'), findsOneWidget);
      expect(find.text('7'), findsOneWidget);
      await step('trainPreviousSet');
      expect(find.text('Complete set 3'), findsOneWidget);
      expect(find.text('98.2'), findsOneWidget);
      expect(find.text('6'), findsOneWidget);

      // Logging set 3 sends what was planned.
      await tester.tap(find.text('Complete set 3'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      final logged = backend.requests.lastWhere((r) => r.key.endsWith('/sets'));
      expect((logged.body! as Map)['loadEntered'], 98.2);
      expect((logged.body! as Map)['reps'], 6);
    },
  );

  testWidgets('any session of the block can be started (FR-TRN-07)', (
    tester,
  ) async {
    final (backend, _) = await openLiveSession(tester, reports: true);
    await tester.tap(find.byKey(const ValueKey('trainChooseSession')));
    await tester.settle();
    expect(find.text('Which session?'), findsOneWidget);
    expect(find.text('Push'), findsWidgets);

    await tester.tap(find.text('Pull'));
    await tester.settle();
    final start = backend.sentTo('POST /api/v1/workouts').single.body! as Map;
    expect(start['sessionTemplateId'], 'pull');
    expect(start['weekNo'], 3);
  });

  testWidgets('completing a set says how it went against last time', (
    tester,
  ) async {
    await openLiveSession(tester);
    await tester.tap(find.text('Start Push'));
    await tester.settle();

    // Last time set 3 was 78.2 × 6; today's target is 88.2 × 7, and one
    // more rep than that.
    await tester.tap(find.bySemanticsLabel('Increase reps'));
    await tester.pump();
    await tester.tap(find.text('Complete set 3'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));
    expect(find.text('Set 3 · 88.2 × 8 vs 78.2 × 6 last time'), findsOneWidget);
    expect(find.text('+236 kg · +50.4%'), findsOneWidget);
    // It goes after a few seconds.
    await tester.pump(const Duration(seconds: 7));
    await tester.pump(const Duration(seconds: 1));
    expect(find.text('+236 kg · +50.4%'), findsNothing);
    await tester.pump(const Duration(seconds: 200));
  });

  testWidgets('a set can carry its effort, as RPE or reps left (FR-TRN-12)', (
    tester,
  ) async {
    final (backend, _) = await openLiveSession(tester);
    await tester.tap(find.text('Start Push'));
    await tester.settle();

    // Out of the way until tapped.
    await tester.ensureVisible(find.text('Effort'));
    await tester.tap(find.text('Effort'));
    await tester.settle();
    expect(find.text('How hard was it?'), findsOneWidget);
    await tester.tap(find.byKey(const ValueKey('effort-rpe-8.5')));
    await tester.settle();
    expect(find.text('@ 8.5'), findsOneWidget);

    await tester.tap(find.text('Complete set 3'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));
    final sent = backend.requests
        .where((r) => r.key == 'POST /api/v1/workouts/$workoutId/sets')
        .last;
    expect((sent.body! as Map)['rpe'], 8.5);
    expect(find.textContaining('88.2 × 7 · @ 8.5'), findsOneWidget);
    // The next set starts with none.
    expect(find.text('Effort'), findsOneWidget);

    // Reps left is the same measure: 2 left is RPE 8.
    await tester.ensureVisible(find.text('Effort'));
    await tester.tap(find.text('Effort'));
    await tester.settle();
    await tester.tap(find.text('Reps left'));
    await tester.settle();
    await tester.tap(find.byKey(const ValueKey('effort-rir-2')));
    await tester.settle();
    expect(find.text('2 RIR'), findsOneWidget);
    await tester.tap(find.text('Complete set 4'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));
    final next = backend.requests
        .where((r) => r.key == 'POST /api/v1/workouts/$workoutId/sets')
        .last;
    expect((next.body! as Map)['rpe'], 8);
    await tester.pump(const Duration(seconds: 200));
  });

  testWidgets(
    'a tick logs any set from its row, and the screen stays put (FR-TRN-08)',
    (tester) async {
      final (backend, _) = await openLiveSession(tester);
      await tester.tap(find.text('Start Push'));
      await tester.settle();

      // Set 3 is open; set 4's row is ticked as its target shows.
      expect(find.bySemanticsLabel('Log set 4, 88.2 × 7'), findsOneWidget);
      await tester.ensureVisible(find.byKey(const ValueKey('trainTickSet')));
      await tester.tap(find.byKey(const ValueKey('trainTickSet')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));

      final sent = backend.requests
          .where((r) => r.key == 'POST /api/v1/workouts/$workoutId/sets')
          .last;
      final body = sent.body! as Map;
      expect(body['setNo'], 4);
      expect(body['loadEntered'], 88.2);
      expect(body['reps'], 7);
      // Set 3 is still the one open, and its rest is running.
      expect(find.text('Complete set 3'), findsOneWidget);
      expect(find.byType(RestPill), findsWidgets);
      // A done set's tick does nothing more.
      expect(find.bySemanticsLabel('Log set 4, 88.2 × 7'), findsNothing);
      await tester.pump(const Duration(seconds: 200));
    },
  );

  testWidgets(
    "an exercise's note is pinned on its card and edited there (FR-TRN-08)",
    (tester) async {
      final (backend, _) = await openLiveSession(tester);
      final bench = pushExercise(0)['exerciseId']! as String;
      backend.handlers['PATCH /api/v1/exercises/$bench'] = (_) =>
          FakeBackend.json(200, <String, Object?>{});
      await tester.tap(find.text('Start Push'));
      await tester.settle();

      await tester.tap(find.byKey(const ValueKey('trainAddNote')));
      await tester.settle();
      await tester.enterText(
        find.byKey(const ValueKey('trainNoteField')),
        'Seat on 4',
      );
      await tester.tap(find.byKey(const ValueKey('trainNoteSave')));
      await tester.settle();

      expect(find.text('Seat on 4'), findsOneWidget);
      final patch = backend.requests
          .where((r) => r.key == 'PATCH /api/v1/exercises/$bench')
          .single;
      expect(patch.body, {'notes': 'Seat on 4'});
    },
  );

  testWidgets('targets have their own colour until done (FR-TRN-09)', (
    tester,
  ) async {
    await openLiveSession(tester);
    await tester.tap(find.text('Start Push'));
    await tester.settle();

    Finder today(String figures, Color colour) => find.byWidgetPredicate(
      (w) =>
          w is Text &&
          w.textSpan != null &&
          w.textSpan!.toPlainText().startsWith(figures) &&
          w.textSpan!.style?.color == colour,
    );
    // Set 4's target in its own colour, set 1 as logged in the usual one.
    expect(today('88.2 × 7  target', TokenColors.textTarget), findsOneWidget);
    expect(today('98.2 × 8', TokenColors.textPrimary), findsOneWidget);
    expect(
      tester.widget<Text>(find.text('Now · target 88.2 × 7')).style?.color,
      TokenColors.textTarget,
    );
  });

  testWidgets(
    'the session shows on the lock screen, and its buttons work there (FR-TRN-10)',
    (tester) async {
      final (backend, alerts) = await openLiveSession(tester);
      await tester.tap(find.text('Start Push'));
      await tester.settle();
      List<Object?> logged() => [
        for (final r in backend.requests)
          if (r.key == 'POST /api/v1/workouts/$workoutId/sets')
            (r.body! as Map)['setNo'],
      ];

      // The set up next, with Done as its target.
      final next = alerts.session!;
      expect(next.title, endsWith(' · Set 3'));
      expect(next.body, startsWith('Target 88.2 × 7 · last time '));
      expect(next.buttons.map((b) => b.label), ['Done 88.2 × 7', 'Open']);

      // Done logs it, as from a watch or the lock screen, and the rest
      // starts, with what comes after it ready.
      notificationActions.add(next.buttons.first.id);
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      expect(logged(), [3]);
      final resting = alerts.session!;
      expect(resting.resting, isTrue);
      expect(resting.title, 'Rest');
      expect(resting.buttons.map((b) => b.label), ['−15 s', '+15 s', 'Skip']);
      expect(resting.afterRest!.title, endsWith(' · Set 4'));
      expect(find.byType(RestPill), findsWidgets);

      // +15 s moves the end of the rest, as the pill's button does.
      notificationActions.add(SessionAction.more.id);
      await tester.pump();
      expect(
        alerts.session!.restEnds,
        resting.restEnds!.add(const Duration(seconds: 15)),
      );

      // Skip ends it, and the set up next shows.
      notificationActions.add(SessionAction.skip.id);
      await tester.pump();
      expect(alerts.session!.resting, isFalse);
      expect(alerts.session!.title, endsWith(' · Set 4'));

      // A Done from before, for a set already logged, logs nothing.
      notificationActions.add(next.buttons.first.id);
      await tester.pump();
      expect(logged(), [3]);
      await tester.pump(const Duration(seconds: 200));
    },
  );

  testWidgets(
    'Done pressed with the app closed is logged when the session opens (FR-TRN-10)',
    (tester) async {
      final (backend, alerts) = await openLiveSession(tester);
      final store = ProviderScope.containerOf(
        tester.element(find.text('Start Push')),
      ).read(deviceStoreProvider);
      await keepDonePress(store, SessionPress.doneId(pushEntryId(0), 3));
      await keepDonePress(store, SessionPress.doneId(pushEntryId(0), 1));
      await tester.tap(find.text('Start Push'));
      await tester.settle();

      // Set 3 is logged; set 1 was done already, so its press is dropped.
      final sent = [
        for (final r in backend.requests)
          if (r.key == 'POST /api/v1/workouts/$workoutId/sets') r.body! as Map,
      ];
      expect(sent.map((b) => b['setNo']), [3]);
      expect(sent.single['workoutExerciseId'], pushEntryId(0));
      expect(store.getString(DeviceKeys.trainingNoticeDone), isNull);
      expect(alerts.session!.resting, isTrue);
      await tester.pump(const Duration(seconds: 200));
    },
  );

  testWidgets('with no connection, sets are kept and sent later (FR-TRN-15)', (
    tester,
  ) async {
    final (backend, _) = await openLiveSession(tester);
    await tester.tap(find.text('Start Push'));
    await tester.settle();
    backend.dropSets();

    await tester.tap(find.text('Complete set 3'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));

    expect(find.text('Offline · 1 on phone'), findsOneWidget);
    expect(find.text('2,020'), findsOneWidget);

    backend.serveTraining();
    await tester.tap(find.text('Complete set 4'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));

    final sent = backend.requests
        .where((r) => r.key == 'POST /api/v1/workouts/$workoutId/sets')
        .toList();
    // Set 3 once while offline, then sets 3 and 4 in order once back.
    expect([for (final r in sent) (r.body! as Map)['setNo']], [3, 3, 4]);
    expect(find.textContaining('on phone'), findsNothing);
    await tester.pump(const Duration(seconds: 100));
  });

  testWidgets('a set the server fails on is kept and sent again, not lost '
      '(D80)', (tester) async {
    final (backend, _) = await openLiveSession(tester);
    await tester.tap(find.text('Start Push'));
    await tester.settle();
    final key = 'POST /api/v1/workouts/$workoutId/sets';
    final served = backend.handlers[key]!;
    backend.handlers[key] = (_) =>
        FakeBackend.problem(503, 'The server is starting.');

    await tester.tap(find.text('Complete set 3'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));

    // Waiting, never shown as an error, and still counted on screen.
    expect(find.textContaining('1 on phone'), findsNothing);
    expect(find.text('Syncing 1'), findsOneWidget);
    expect(find.text('2,020'), findsOneWidget);

    backend.handlers[key] = served;
    await tester.tap(find.text('Complete set 4'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));

    final sent = backend.requests.where((r) => r.key == key).toList();
    expect([for (final r in sent) (r.body! as Map)['setNo']], [3, 3, 4]);
    expect(find.text('Syncing 1'), findsNothing);
    await tester.pump(const Duration(seconds: 100));
  });

  testWidgets('a set logged on another device first is let go, the saved '
      'session is shown, and it says so once (D80)', (tester) async {
    final (backend, _) = await openLiveSession(tester);
    await tester.tap(find.text('Start Push'));
    await tester.settle();
    final reads = backend.sentTo('GET /api/v1/workouts/$workoutId').length;
    backend.handlers['POST /api/v1/workouts/$workoutId/sets'] = (_) =>
        FakeBackend.problem(
          409,
          'That set is already logged; change it instead.',
        );

    await tester.tap(find.text('Complete set 3'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));

    expect(find.textContaining('Changed on another device'), findsOneWidget);
    expect(
      backend.sentTo('GET /api/v1/workouts/$workoutId'),
      hasLength(reads + 1),
    );
    expect(find.textContaining('on phone'), findsNothing);
    await tester.pump(const Duration(seconds: 100));
  });

  testWidgets(
    'with no connection, a session starts from its preview (FR-TRN-15)',
    (tester) async {
      final (backend, _) = await openLiveSession(tester);
      expect(backend.sentTo('GET /api/v1/training/preview'), isNotEmpty);
      backend.dropTraining();

      await tester.tap(find.text('Start Push'));
      await tester.settle();

      expect(find.text('Offline · 1 on phone'), findsOneWidget);
      expect(find.text('Complete set 1'), findsOneWidget);
      final start = backend.sentTo('POST /api/v1/workouts').first.body! as Map;
      final id = start['id']! as String;
      final exerciseIds = (start['exerciseIds']! as List).cast<String>();
      expect(
        exerciseIds,
        hasLength((pushWeek3()['exercises']! as List).length),
      );

      // Back online: the start goes first, then the set, which refers to an
      // exercise id the phone made.
      backend.serveTraining();
      final view = {...pushWeek3(), 'id': id};
      backend.handlers['POST /api/v1/workouts'] = (_) =>
          FakeBackend.json(201, view);
      backend.handlers['POST /api/v1/workouts/$id/sets'] = (_) =>
          FakeBackend.json(200, view);
      await tester.tap(find.text('Complete set 1'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));

      final replayed = backend.sentTo('POST /api/v1/workouts');
      // Every try, offline or not, is the same start.
      expect({for (final r in replayed) (r.body! as Map)['id']}, {id});
      expect((replayed.last.body! as Map)['exerciseIds'], exerciseIds);
      expect((replayed.last.body! as Map)['startedAt'], isNotNull);
      final set = backend.sentTo('POST /api/v1/workouts/$id/sets').single;
      expect(exerciseIds, contains((set.body! as Map)['workoutExerciseId']));
      expect(find.textContaining('on phone'), findsNothing);
      await tester.pump(const Duration(seconds: 100));
    },
  );

  testWidgets(
    'with no connection, a session finishes on the phone and syncs later '
    '(FR-TRN-15, NFR-UX-06)',
    (tester) async {
      final (backend, _) = await openLiveSession(tester);
      await tester.tap(find.text('Start Push'));
      await tester.settle();
      backend.dropSets();
      final finishKey = 'POST /api/v1/workouts/$workoutId/finish';
      backend.handlers[finishKey] = (_) =>
          throw const SocketException('No connection');

      await tester.tap(find.text('Complete set 3'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      await tester.tap(find.text('Finish'));
      await tester.settle();
      await tester.tap(find.text('Finish').last);
      await tester.settle();

      // The summary, worked out on the phone: no error, the burn to come.
      expect(find.text('SESSION COMPLETE'), findsOneWidget);
      expect(find.text('When online'), findsOneWidget);
      expect(find.textContaining('Saved on phone'), findsOneWidget);
      expect(find.textContaining("Couldn't reach"), findsNothing);
      expect(backend.sentTo(finishKey), isEmpty);

      // Back online: the set, then the finish, in order.
      final view = backend.serveTraining();
      backend.handlers[finishKey] = (_) =>
          FakeBackend.json(200, {...view, 'status': 'FINISHED'});
      // Train reaches the server again, and what waited goes by itself.
      await tester.tap(find.text('Done'));
      await tester.settle();

      expect(
        backend.sentTo('POST /api/v1/workouts/$workoutId/sets'),
        isNotEmpty,
      );
      final finish = backend.sentTo(finishKey);
      expect(finish, hasLength(1));
      expect((finish.single.body! as Map)['endedAt'], isNotNull);
      expect(find.textContaining('on phone'), findsNothing);
      await tester.pump(const Duration(seconds: 100));
    },
  );

  testWidgets(
    'a session the server no longer has is let go, and the block carries on',
    (tester) async {
      tester.usePhoneScreen();
      final backend = FakeBackend()..serveTraining(underWay: true);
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
      expect(find.text('Back to the session'), findsOneWidget);

      // Discarded on another device: the server has nothing under way.
      backend.serveTraining();
      backend.handlers['GET /api/v1/workouts/$workoutId'] = (_) =>
          FakeBackend.json(404, {'status': 404, 'detail': 'No such session'});
      await tester.tap(find.text('Back to the session'));
      await tester.settle();

      expect(find.textContaining('no longer saved'), findsOneWidget);
      expect(find.text('Back to the session'), findsNothing);
      expect(find.text('Start Push'), findsOneWidget);
      expect(backend.sentTo('DELETE /api/v1/workouts/$workoutId'), isEmpty);
      await tester.pump(const Duration(seconds: 100));
    },
  );

  group('what changed since (FR-SYNC-03)', () {
    /// Runs a check the way the app does, without waiting on it, and lets
    /// it finish.
    Future<void> checkNow(WidgetTester tester, {bool now = true}) async {
      unawaited(
        ProviderScope.containerOf(
          tester.element(find.byType(LiveSessionScreen)),
        ).read(changeCheckProvider.notifier).check(now: now),
      );
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
    }

    testWidgets('the phone asks where to start, then from there', (
      tester,
    ) async {
      final (backend, _) = await openLiveSession(tester);
      await tester.tap(find.text('Start Push'));
      await tester.settle();
      expect(backend.syncAskedSince.first, isNull);

      backend.syncCursor = 7;
      await checkNow(tester);
      await checkNow(tester);
      expect(backend.syncAskedSince.skip(1), [1, 7]);
      // Asked moments ago: opening and coming back close together ask once.
      await checkNow(tester, now: false);
      expect(backend.syncAskedSince, hasLength(3));
      await tester.pump(const Duration(seconds: 100));
    });

    testWidgets('a set changed on another device reads the session again', (
      tester,
    ) async {
      final (backend, _) = await openLiveSession(tester);
      await tester.tap(find.text('Start Push'));
      await tester.settle();
      final reads = backend.sentTo('GET /api/v1/workouts/$workoutId').length;

      backend.syncChanges.add({
        'kind': 'set',
        'id': '7a000000-0000-4000-8000-0000000000f1',
        'parentId': workoutId,
        'version': 2,
        'deleted': false,
      });
      await checkNow(tester);

      expect(
        backend.sentTo('GET /api/v1/workouts/$workoutId'),
        hasLength(reads + 1),
      );
      await tester.pump(const Duration(seconds: 100));
    });

    testWidgets('changes to something else leave the session as it is', (
      tester,
    ) async {
      final (backend, _) = await openLiveSession(tester);
      await tester.tap(find.text('Start Push'));
      await tester.settle();
      final reads = backend.sentTo('GET /api/v1/workouts/$workoutId').length;

      backend.syncChanges.add({
        'kind': 'food',
        'id': '7a000000-0000-4000-8000-0000000000f2',
        'parentId': null,
        'version': 2,
        'deleted': false,
      });
      await checkNow(tester);

      expect(
        backend.sentTo('GET /api/v1/workouts/$workoutId'),
        hasLength(reads),
      );
      await tester.pump(const Duration(seconds: 100));
    });

    testWidgets('a session discarded on another device leaves the phone', (
      tester,
    ) async {
      final (backend, _) = await openLiveSession(tester);
      await tester.tap(find.text('Start Push'));
      await tester.settle();

      backend.serveTraining();
      backend.syncChanges.add({
        'kind': 'session',
        'id': workoutId,
        'parentId': null,
        'version': 3,
        'deleted': true,
      });
      await checkNow(tester);
      await tester.settle();

      expect(find.textContaining('no longer saved'), findsOneWidget);
      expect(find.text('Start Push'), findsOneWidget);
      expect(backend.sentTo('DELETE /api/v1/workouts/$workoutId'), isEmpty);
      await tester.pump(const Duration(seconds: 100));
    });
  });

  testWidgets('finishing says how many sets are left out, if any', (
    tester,
  ) async {
    await openLiveSession(tester);
    await tester.tap(find.text('Start Push'));
    await tester.settle();
    expect(find.text('2 of 18 sets'), findsOneWidget);

    await tester.tap(find.text('Finish'));
    await tester.settle();
    expect(find.text('Finish this session?'), findsOneWidget);
    expect(
      find.text(
        '16 sets still to do are left out. You can edit the session afterwards.',
      ),
      findsOneWidget,
    );
  });

  testWidgets('with every set done, the dock finishes the session', (
    tester,
  ) async {
    final (backend, _) = await openLiveSession(tester);
    final view = pushWeek3();
    for (final e in (view['exercises']! as List).cast<Map<String, Object?>>()) {
      for (final r in (e['sets']! as List).cast<Map<String, Object?>>()) {
        r
          ..['done'] = true
          ..['id'] = 'set-${e['id']}-${r['setNo']}'
          ..['kind'] = 'WORKING'
          ..['loadEntered'] = 50
          ..['loadCounted'] = 50
          ..['reps'] = 8;
      }
    }
    backend
      ..handlers['POST /api/v1/workouts'] = ((_) => FakeBackend.json(201, view))
      ..handlers['GET /api/v1/workouts/$workoutId'] = ((_) =>
          FakeBackend.json(200, view));
    await tester.tap(find.text('Start Push'));
    await tester.settle();

    // No greyed-out "All sets done": the dock's Finish, beside the header's.
    expect(find.text('All sets done'), findsNothing);
    expect(find.text('Finish'), findsNWidgets(2));
    await tester.tap(find.text('Finish').last);
    await tester.settle();
    expect(find.text('Finish this session?'), findsOneWidget);
  });

  testWidgets('no rest after the last set of the last exercise', (
    tester,
  ) async {
    final (backend, alerts) = await openLiveSession(tester);
    final view = pushWeek3();
    final exercises = (view['exercises']! as List).cast<Map<String, Object?>>();
    // Everything done but the last exercise's last set.
    for (final e in exercises) {
      final sets = (e['sets']! as List).cast<Map<String, Object?>>();
      for (final r in sets) {
        if (identical(e, exercises.last) && identical(r, sets.last)) continue;
        r
          ..['done'] = true
          ..['id'] = 'set-${e['id']}-${r['setNo']}'
          ..['kind'] = 'WORKING'
          ..['loadEntered'] = 50
          ..['loadCounted'] = 50
          ..['reps'] = 8;
      }
    }
    final lastSet = ((exercises.last['sets']! as List).last as Map)['setNo'];
    backend
      ..handlers['POST /api/v1/workouts'] = ((_) => FakeBackend.json(201, view))
      ..handlers['GET /api/v1/workouts/$workoutId'] = ((_) =>
          FakeBackend.json(200, view))
      ..handlers['POST /api/v1/workouts/$workoutId/sets'] = ((_) =>
          FakeBackend.json(200, const <String, Object?>{}));
    await tester.tap(find.text('Start Push'));
    await tester.settle();

    // The dock goes to the set left, then logs it.
    await tester.tap(find.textContaining('Next: '));
    await tester.pump();
    await tester.tap(find.text('Complete set $lastSet'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));
    expect(alerts.scheduled, isEmpty);
    expect(find.text('Finish'), findsNWidgets(2));
  });

  testWidgets('with every set done, finishing gives no warning', (
    tester,
  ) async {
    final (backend, _) = await openLiveSession(tester);
    final allDone = {...pushWeek3(), 'setsDone': 18};
    backend
      ..handlers['POST /api/v1/workouts'] = ((_) =>
          FakeBackend.json(201, allDone))
      ..handlers['GET /api/v1/workouts/${allDone['id']}'] = ((_) =>
          FakeBackend.json(200, allDone));
    await tester.tap(find.text('Start Push'));
    await tester.settle();
    expect(find.text('18 of 18 sets'), findsOneWidget);

    await tester.tap(find.text('Finish'));
    await tester.settle();
    expect(find.text('Finish this session?'), findsOneWidget);
    expect(find.text('All 18 sets are done.'), findsOneWidget);
    expect(find.textContaining('left out'), findsNothing);
  });

  testWidgets(
    'finishing streams in the coach\'s session review, asked once (FR-TRN-13, '
    'FR-COACH-03)',
    (tester) async {
      final (backend, _) = await openLiveSession(tester);
      final finished = {
        ...pushWeek3(),
        'status': 'FINISHED',
        'endedAt': '2026-12-01T08:05:00Z',
        'summary': {
          'durationMinutes': 65,
          'sets': 2,
          'percentChange': 6,
          'byExercise': <Object?>[],
          'records': <Object?>[],
          'activeKcal': null,
          'blockComplete': false,
        },
      };
      final reviewKey = 'POST /api/v1/reviews/sessions/$workoutId';
      backend.handlers[reviewKey] = (_) => sse([
        ('phase', {'phase': 'CHECKING_DATA'}),
        ('text', {'delta': '## Push, week 3\nBench moved up'}),
        (
          'done',
          coachOutput(
            task: 'session_review',
            body: '## Push, week 3\nBench moved up a rep {{stat:s1}}.',
          ),
        ),
      ]);
      await tester.tap(find.text('Start Push'));
      await tester.settle();
      backend
        ..handlers['POST /api/v1/workouts/$workoutId/finish'] = ((_) =>
            FakeBackend.json(200, finished))
        ..handlers['GET /api/v1/workouts/$workoutId'] = ((_) =>
            FakeBackend.json(200, finished));

      await tester.tap(find.text('Finish'));
      await tester.settle();
      await tester.tap(find.text('Finish').last);
      await tester.settle();

      expect(find.text('SESSION COMPLETE'), findsOneWidget);
      expect(find.text("COACH'S REVIEW"), findsOneWidget);
      expect(find.text('Push, week 3'), findsOneWidget);
      expect(find.textContaining('Bench moved up a rep'), findsOneWidget);
      // Only a session opened from Sessions looks for an earlier review.
      expect(backend.sentTo('GET /api/v1/reviews'), isEmpty);

      // Scrolling the review away and back doesn't ask the coach again.
      await tester.drag(find.byType(Scrollable).first, const Offset(0, -2000));
      await tester.settle();
      await tester.drag(find.byType(Scrollable).first, const Offset(0, 2000));
      await tester.settle();
      expect(backend.sentTo(reviewKey), hasLength(1));
    },
  );

  testWidgets(
    'the session menu switches lightening after a short set, and the suggestions follow (SPEC §5.6)',
    (tester) async {
      final (backend, _) = await openLiveSession(tester);
      await tester.tap(find.text('Start Push'));
      await tester.settle();

      await tester.tap(find.byKey(const ValueKey('trainSessionMenu')));
      await tester.settle();
      final item = find.byKey(const ValueKey('trainAutoAdjust'));
      expect(item, findsOneWidget);
      expect(tester.widget<CheckedPopupMenuItem<String>>(item).checked, isTrue);
      final reloads = backend.requests
          .where((r) => r.key.startsWith('GET /api/v1/workouts/'))
          .length;
      await tester.tap(find.text('Lighten after a short set'));
      await tester.settle();

      final patch =
          backend.requests
                  .lastWhere((r) => r.key == 'PATCH /api/v1/settings')
                  .body!
              as Map;
      expect(patch, {'training.autoAdjust': false});
      // The session comes from the server again, with its new suggestions.
      expect(
        backend.requests
            .where((r) => r.key.startsWith('GET /api/v1/workouts/'))
            .length,
        greaterThan(reloads),
      );

      await tester.tap(find.byKey(const ValueKey('trainSessionMenu')));
      await tester.settle();
      expect(
        tester
            .widget<CheckedPopupMenuItem<String>>(
              find.byKey(const ValueKey('trainAutoAdjust')),
            )
            .checked,
        isFalse,
      );
    },
  );
}
