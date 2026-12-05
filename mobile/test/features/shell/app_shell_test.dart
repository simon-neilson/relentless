import 'dart:async';

import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:relentless/features/coaching/coach_screen.dart';
import 'package:relentless/features/log/universal_input.dart';
import 'package:relentless/features/profile/profile_screen.dart';
import 'package:relentless/features/today/today_screen.dart';
import 'package:relentless/features/trends/trends_screen.dart';
import 'package:relentless/routing/app_routes.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

void main() {
  testWidgets('the bottom bar has the five tabs in order', (tester) async {
    await tester.pumpApp();
    await tester.skipSplash();

    final labels = ['Today', 'Log', 'Workout', 'Trends', 'Coach'];
    for (final (index, label) in labels.indexed) {
      expect(
        find.bySemanticsLabel('$label, tab ${index + 1} of 5'),
        findsOneWidget,
      );
    }
  });

  testWidgets('tapping a tab shows it', (tester) async {
    await tester.pumpApp();
    await tester.skipSplash();
    expect(find.byType(TodayScreen), findsOneWidget);

    await tester.tap(find.bySemanticsLabel('Coach, tab 5 of 5'));
    await tester.pumpAndSettle();

    expect(find.byType(CoachScreen), findsOneWidget);
    expect(find.byType(TodayScreen), findsNothing);
  });

  testWidgets('the avatar opens Profile, and back returns', (tester) async {
    await tester.pumpApp();
    await tester.skipSplash();

    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    expect(find.byType(ProfileScreen), findsOneWidget);
    expect(find.text('Search settings'), findsOneWidget);
    expect(find.text('Coach & AI'), findsOneWidget);

    await tester.tap(find.byTooltip('Back'));
    await tester.pumpAndSettle();
    expect(find.byType(ProfileScreen), findsNothing);
    expect(find.byType(TodayScreen), findsOneWidget);
  });

  group('the Goals layout (D51)', () {
    Future<void> pumpGoalsLayout(WidgetTester tester) async {
      tester.usePhoneScreen();
      await tester.pumpApp(
        backend: FakeBackend(settings: {'ui.goalsLayout': true}),
      );
      await tester.skipSplash();
      await tester.settle();
    }

    testWidgets('the bar is Today, Goals, Add, your categories and Coach', (
      tester,
    ) async {
      await pumpGoalsLayout(tester);

      final labels = ['Today', 'Goals', 'Add', 'Workout', 'Coach'];
      for (final (index, label) in labels.indexed) {
        expect(
          find.bySemanticsLabel('$label, tab ${index + 1} of 5'),
          findsOneWidget,
        );
      }
      expect(find.bySemanticsLabel(RegExp('^Log, tab')), findsNothing);
      expect(find.bySemanticsLabel(RegExp('^Trends, tab')), findsNothing);
    });

    testWidgets('Goals shows the goals, then everything else', (tester) async {
      await pumpGoalsLayout(tester);

      await tester.tap(find.bySemanticsLabel('Goals, tab 2 of 5'));
      await tester.settle();

      final screen = tester.widget<TrendsScreen>(find.byType(TrendsScreen));
      expect(screen.asGoals, isTrue);
      expect(
        find.byKey(const ValueKey('trendsGoals')).evaluate().length +
            find.byKey(const ValueKey('goalsTabEmpty')).evaluate().length,
        1,
      );
      await tester.scrollUntilVisible(
        find.text('EVERYTHING ELSE'),
        200,
        scrollable: find.byType(Scrollable).first,
      );
      expect(find.text('EVERYTHING ELSE'), findsOneWidget);
    });

    testWidgets('Add opens the quick log over the screen', (tester) async {
      await pumpGoalsLayout(tester);

      await tester.tap(find.bySemanticsLabel('Add, tab 3 of 5'));
      await tester.pumpAndSettle();

      expect(find.byType(QuickLogSheet), findsOneWidget);
      expect(find.byType(TodayScreen), findsOneWidget);
    });

    testWidgets('Add has Type and Measure across the top (FR-NLI-11)', (
      tester,
    ) async {
      await pumpGoalsLayout(tester);
      await tester.tap(find.bySemanticsLabel('Add, tab 3 of 5'));
      await tester.pumpAndSettle();

      expect(find.byKey(const ValueKey('addHeader')), findsOneWidget);
      expect(find.byKey(const ValueKey('addType')), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('addMeasure')));
      await tester.pump();

      expect(find.text('Measurements today: '), findsOneWidget);
    });
  });

  testWidgets('Settings → Menu switches the Goals layout on for the account', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    expect(find.bySemanticsLabel('Log, tab 2 of 5'), findsOneWidget);

    unawaited(
      GoRouter.of(tester.element(find.byType(TodayScreen)))
          .push(AppRoutes.settingsMenu),
    );
    await tester.settle();
    await tester.tap(find.byKey(const ValueKey('goalsLayoutSwitch')));
    await tester.settle();

    final patch = backend.requests.lastWhere(
      (request) => request.key == 'PATCH /api/v1/settings',
    );
    expect(patch.body, {'ui.goalsLayout': true});

    await tester.tap(find.byTooltip('Back'));
    await tester.settle();
    expect(find.bySemanticsLabel('Goals, tab 2 of 5'), findsOneWidget);
  });
}
