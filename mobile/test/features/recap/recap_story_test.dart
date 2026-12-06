import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart' show MediaQuery;
import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/coaching/output_screen.dart';
import 'package:relentless/features/privacy/share_file.dart';
import 'package:relentless/features/recap/recap_share.dart';
import 'package:relentless/features/recap/recap_story_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import 'recap_fixture.dart';

/// Your week (FR-COACH-11): Today's card and the story, with a made-up week.
void main() {
  // A Monday: the first day of the week after the story's.
  final monday = DateTime(2026, 6, 15, 10);

  Future<FakeBackend> pumpToday(
    WidgetTester tester, {
    List<Override> overrides = const [],
  }) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/recap/week'] = (_) =>
        FakeBackend.json(200, recapWeek);
    await tester.pumpApp(
      backend: backend,
      overrides: [clockProvider.overrideWithValue(() => monday), ...overrides],
    );
    await tester.skipSplash();
    return backend;
  }

  testWidgets('Today offers last week, and the story taps through it', (
    tester,
  ) async {
    await pumpToday(tester);

    expect(find.text('1 of 2 goals on track'), findsOneWidget);
    expect(find.text('Walk more: 3 days in a row'), findsOneWidget);

    await tester.tap(find.text('1 of 2 goals on track'));
    await tester.settle();
    expect(find.byType(RecapStoryScreen), findsOneWidget);
    expect(find.text('1 of 2'), findsOneWidget);

    // The right side moves on: the first goal's days met.
    await tester.tapAt(const Offset(350, 400));
    await tester.settle();
    expect(find.text('6 of 7'), findsOneWidget);
    expect(find.text('days at 8,000 steps or more'), findsOneWidget);
    expect(find.text('4 days in a row'), findsOneWidget);

    // The left side goes back.
    await tester.tapAt(const Offset(30, 400));
    await tester.settle();
    expect(find.text('1 of 2'), findsOneWidget);
  });

  testWidgets('a goal that slipped is said softly, and the last card says '
      'what next week needs', (tester) async {
    await pumpToday(tester);
    await tester.tap(find.text('1 of 2 goals on track'));
    await tester.settle();
    for (var i = 0; i < 2; i++) {
      await tester.tapAt(const Offset(350, 400));
      await tester.settle();
    }
    expect(find.text('Behind'), findsOneWidget);
    expect(
      find.textContaining(RegExp('missed|failed', caseSensitive: false)),
      findsNothing,
    );

    for (var i = 0; i < 2; i++) {
      await tester.tapAt(const Offset(350, 400));
      await tester.settle();
    }
    expect(find.text('3 sessions keeps Workouts on pace'), findsOneWidget);
    expect(find.text("Read your coach's review"), findsOneWidget);
    expect(find.text('Earlier weeks'), findsOneWidget);
  });

  testWidgets('each card moves on by itself, unless motion is reduced', (
    tester,
  ) async {
    await pumpToday(tester);
    await tester.tap(find.text('1 of 2 goals on track'));
    await tester.settle();
    await tester.pump(const Duration(seconds: 8));
    await tester.settle();
    expect(find.text('6 of 7'), findsOneWidget);
  });

  testWidgets('with reduced motion, cards wait for a tap', (tester) async {
    await pumpToday(tester);
    await tester.tap(find.text('1 of 2 goals on track'));
    await tester.settle();
    final context = tester.element(find.byType(RecapStoryScreen));
    expect(MediaQuery.of(context).disableAnimations, isFalse);
    tester.platformDispatcher.accessibilityFeaturesTestValue =
        const FakeAccessibilityFeatures(disableAnimations: true);
    addTearDown(tester.platformDispatcher.clearAccessibilityFeaturesTestValue);
    // Opened again with reduced motion on.
    await tester.tapAt(const Offset(370, 40));
    await tester.settle();
    await tester.tap(find.text('1 of 2 goals on track'));
    await tester.settle();
    await tester.pump(const Duration(seconds: 10));
    await tester.settle();
    expect(find.text('1 of 2'), findsOneWidget);
  });

  testWidgets('a card shares as an image made on the phone, with names '
      'hidden by default (FR-COACH-12)', (tester) async {
    final shared = <({String name, String mimeType, int size})>[];
    await pumpToday(
      tester,
      overrides: [
        shareFileProvider.overrideWithValue(({
          required name,
          required mimeType,
          required bytes,
        }) async {
          shared.add((name: name, mimeType: mimeType, size: bytes.length));
        }),
      ],
    );
    await tester.tap(find.text('1 of 2 goals on track'));
    await tester.settle();
    await tester.tapAt(const Offset(200, 400));
    await tester.settle();

    await tester.tap(find.byTooltip('Share this card'));
    await tester.settle();
    final dialog = find.byType(RecapShareDialog);
    expect(dialog, findsOneWidget);
    // The goal's name gives way to its kind, and the image has no button.
    expect(
      find.descendant(of: dialog, matching: find.text('DAILY GOAL')),
      findsOneWidget,
    );
    expect(
      find.descendant(of: dialog, matching: find.text('WALK MORE')),
      findsNothing,
    );
    expect(
      find.descendant(of: dialog, matching: find.text('Open goal')),
      findsNothing,
    );

    await tester.tap(find.text('Hide names'));
    await tester.settle();
    expect(
      find.descendant(of: dialog, matching: find.text('WALK MORE')),
      findsOneWidget,
    );

    // Making the image takes real time, longer on a slow runner, so wait on
    // the share itself rather than a fixed delay.
    await tester.runAsync(() async {
      await tester.tap(find.text('Share image'));
      final deadline = DateTime.now().add(const Duration(seconds: 30));
      while (shared.isEmpty && DateTime.now().isBefore(deadline)) {
        await Future<void>.delayed(const Duration(milliseconds: 50));
      }
    });
    await tester.settle();
    expect(shared, hasLength(1));
    expect(shared.single.name, 'your-week-2026-06-08.png');
    expect(shared.single.mimeType, 'image/png');
    expect(shared.single.size, greaterThan(1000));
    expect(find.byType(RecapShareDialog), findsNothing);
  });

  testWidgets("the last card's button opens the coach's weekly review", (
    tester,
  ) async {
    await pumpToday(tester);
    await tester.tap(find.text('1 of 2 goals on track'));
    await tester.settle();
    for (var i = 0; i < 4; i++) {
      await tester.tapAt(const Offset(350, 400));
      await tester.settle();
    }

    await tester.tap(find.text("Read your coach's review"));
    await tester.settle();

    // Pushed over the story, the review built the tab shell a second time
    // and showed nothing.
    expect(tester.takeException(), isNull);
    expect(find.byType(WeeklyReviewScreen), findsOneWidget);
  });
}
