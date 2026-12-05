import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/log/log_screen.dart';
import 'package:relentless/features/log/universal_input.dart';
import 'package:relentless/routing/app_routes.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_log_backend.dart';
import 'log_test_helpers.dart';

void main() {
  const messages =
      'POST /api/v1/conversations/${FakeLogBackend.conversationId}/messages';

  Future<void> tell(WidgetTester tester, String text) async {
    // The bar's Add on a tab; the floating button over a screen above them.
    final add = find.bySemanticsLabel('Add, tab 3 of 5');
    await tester.tap(tester.any(add) ? add : find.byTooltip('Tell the coach'));
    await tester.settle();
    expect(find.byType(QuickLogSheet), findsOneWidget);
    await tester.say(text);
  }

  group('type or talk on every screen (FR-NLI-01, FR-NLI-04)', () {
    testWidgets('is off when its switch is off', (tester) async {
      await startApp(tester);
      await tester.tap(find.bySemanticsLabel('Profile'));
      await tester.settle();

      expect(find.byTooltip('Tell the coach'), findsNothing);
    });

    testWidgets('the bar\'s Add does its job on the tabs, and it floats over '
        'other screens (FR-NLI-11)', (tester) async {
      await startApp(tester, universalInput: true);
      expect(find.byTooltip('Tell the coach'), findsNothing);
      expect(find.bySemanticsLabel('Add, tab 3 of 5'), findsOneWidget);

      await tester.tap(find.bySemanticsLabel('Profile'));
      await tester.settle();
      expect(find.byTooltip('Tell the coach'), findsOneWidget);
    });

    testWidgets('sends with the tab as context and shows the card inline', (
      tester,
    ) async {
      final log = await startApp(tester, universalInput: true);
      log.onMessage = (_, _) => [
        log.logged([log.food('Flat white', kcal: 120)]),
        FakeLogBackend.text('Logged a flat white.'),
      ];

      await tell(tester, 'flat white');

      expect((log.backend.sentTo(messages).single.body! as Json)['screen'], {
        'screen': 'today',
        'date': '2026-11-29',
      });
      // The message, processed, with the reply folded inside it.
      expect(find.text('120 kcal'), findsOneWidget);
      expect(find.text('Logged a flat white.'), findsNothing);
      // Undo on the sheet's own toast, and inside the message.
      expect(find.widgetWithText(SnackBarAction, 'Undo'), findsOneWidget);

      await tester.openProcessed('flat white');
      expect(find.text('Logged a flat white.'), findsOneWidget);
      await tester.tap(find.bySemanticsLabel('Undo').first);
      await tester.settle();
      expect(log.undone, hasLength(1));
    });

    testWidgets('a question is answered in the sheet', (tester) async {
      final log = await startApp(tester, universalInput: true);
      log.onMessage = (_, _) => [log.question('yes_no', 'Was it a large?')];
      log.onAnswer = (_) => [FakeLogBackend.text('Large it is.')];

      await tell(tester, 'flat white');
      await tester.tap(find.text('Yes'));
      await tester.settle();

      expect(find.text('Large it is.'), findsOneWidget);
    });

    testWidgets('on the day view, the day goes with it', (tester) async {
      final log = await startApp(
        tester,
        universalInput: true,
        prepare: (log) =>
            log.serveDays(DateTime(2026, 11, 20), DateTime(2026, 11, 29)),
      );
      await tester.goTo(AppRoutes.log);
      await tester.settle();
      await tester.tap(
        find.bySemanticsLabel('Logging to Today. Change the day'),
      );
      await tester.settle();
      await tester.tap(find.text('Look at Today'));
      await tester.settle();
      await tester.tap(find.byTooltip('Day before'));
      await tester.settle();

      await tell(tester, 'add a latte');

      expect((log.backend.sentTo(messages).single.body! as Json)['screen'], {
        'screen': 'day',
        'date': '2026-11-28',
      });
    });

    testWidgets('Open in Log goes to the full chat', (tester) async {
      final log = await startApp(tester, universalInput: true);
      log.onMessage = (_, _) => [FakeLogBackend.text('Noted.')];
      await tell(tester, 'a banana');

      await tester.tap(find.text('Open in Log'));
      await tester.settle();

      expect(find.byType(QuickLogSheet), findsNothing);
      expect(find.byType(LogScreen), findsOneWidget);
      expect(find.text('a banana'), findsOneWidget);
      expect(find.text('Noted.'), findsOneWidget);
    });
  });

  test('screen context names the screen, with its day', () {
    DateTime now() => DateTime(2026, 11, 29, 10);
    expect(screenContext('/train', now), {
      'screen': 'train',
      'date': '2026-11-29',
    });
    expect(screenContext('/log/day/2026-11-20', now), {
      'screen': 'day',
      'date': '2026-11-20',
    });
    expect(screenContext('/log/day/2026-11-20/history', now), {
      'screen': 'history',
      'date': '2026-11-20',
    });
    expect(screenContext('/profile/coach/abc', now)['screen'], 'your_coach');
    expect(screenContext('/settings', now)['screen'], 'settings');
  });

  test('hides over screens with their own bottom buttons', () {
    expect(hidesQuickLog('/train-session/abc'), isTrue);
    expect(hidesQuickLog('/log/body-photos/camera'), isTrue);
    expect(hidesQuickLog('/tour'), isTrue);
    expect(hidesQuickLog('/train'), isFalse);
    expect(hidesQuickLog('/today'), isFalse);
  });
}
