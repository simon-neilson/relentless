import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/coaching/coach_screen.dart';
import 'package:relentless/features/profile/profile_screen.dart';
import 'package:relentless/features/today/today_screen.dart';

import '../../helpers/app_harness.dart';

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
    expect(find.text('Your coach'), findsOneWidget);

    await tester.tap(find.byTooltip('Back'));
    await tester.pumpAndSettle();
    expect(find.byType(ProfileScreen), findsNothing);
    expect(find.byType(TodayScreen), findsOneWidget);
  });
}
