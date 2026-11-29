import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/profile/profile_screen.dart';
import 'package:relentless/routing/app_routes.dart';

import '../../helpers/app_harness.dart';

void main() {
  testWidgets('the bottom bar has the five tabs in order', (tester) async {
    await tester.pumpApp(destination: AppRoutes.today);
    await tester.skipSplash();

    final labels = ['Today', 'Log', 'Train', 'Trends', 'Coach'];
    for (final (index, label) in labels.indexed) {
      expect(
        find.bySemanticsLabel('$label, tab ${index + 1} of 5'),
        findsOneWidget,
      );
    }
  });

  testWidgets('tapping a tab shows it', (tester) async {
    await tester.pumpApp(destination: AppRoutes.today);
    await tester.skipSplash();
    expect(find.text('COMING IN M6'), findsOneWidget);

    await tester.tap(find.bySemanticsLabel('Train, tab 3 of 5'));
    await tester.pumpAndSettle();

    expect(find.text('COMING IN M7'), findsOneWidget);
    expect(find.text('COMING IN M6'), findsNothing);
  });

  testWidgets('the avatar opens Profile, and back returns', (tester) async {
    await tester.pumpApp(destination: AppRoutes.today);
    await tester.skipSplash();

    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    expect(find.byType(ProfileScreen), findsOneWidget);
    expect(find.text('Your coach'), findsOneWidget);

    await tester.tap(find.byTooltip('Back'));
    await tester.pumpAndSettle();
    expect(find.byType(ProfileScreen), findsNothing);
    expect(find.text('COMING IN M6'), findsOneWidget);
  });
}
