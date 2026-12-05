import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/problems/something_off_sheet.dart';
import 'package:relentless/features/profile/profile_details_screen.dart';
import 'package:relentless/features/profile/profile_screen.dart';
import 'package:relentless/features/settings/structure/setting_sheet.dart';
import 'package:relentless/features/settings/structure/settings_search_screen.dart';
import 'package:relentless/routing/app_routes.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Search settings, the short top level, landing on a control and the
/// generated sheet (FR-SET-08 to FR-SET-10). Settings here are made up.
void main() {
  final input = find.byKey(const ValueKey('settingsSearchInput'));

  Future<FakeBackend> openSearch(
    WidgetTester tester, {
    FakeBackend? backend,
    bool advancedTools = false,
  }) async {
    final fake = await tester.pumpApp(
      backend: backend,
      advancedTools: advancedTools,
    );
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('settingsSearchField')));
    await tester.pumpAndSettle();
    expect(find.byType(SettingsSearchScreen), findsOneWidget);
    return fake;
  }

  Future<void> type(WidgetTester tester, String words) async {
    await tester.enterText(input, words);
    await tester.pumpAndSettle();
  }

  testWidgets('Profile is one short level: search, the categories and Sign '
      'out', (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp();
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();

    expect(find.byType(ProfileScreen), findsOneWidget);
    for (final category in [
      'Your details',
      'Coach & AI',
      'Notifications',
      'Sessions & training',
      'Apps & devices',
      'Privacy & security',
      'Help & advanced',
      'Sign out',
    ]) {
      expect(find.text(category), findsOneWidget, reason: category);
    }
    // Money shows only while it's offered.
    expect(find.text('Money'), findsNothing);
    // It fits the screen without scrolling.
    expect(
      tester.getBottomLeft(find.text('Sign out')).dy,
      lessThan(tester.view.physicalSize.height / tester.view.devicePixelRatio),
    );
  });

  testWidgets('a word it\'s also called finds it, and the result lands on '
      'the control, glowing; back keeps the words', (tester) async {
    await openSearch(tester);
    await type(tester, 'pounds');

    expect(find.text('Gym weights'), findsOneWidget);
    expect(find.textContaining('Also called “pounds'), findsWidgets);

    await tester.tap(find.text('Gym weights'));
    await tester.pumpAndSettle();
    expect(find.byType(ProfileDetailsScreen), findsOneWidget);
    expect(
      find.byKey(const ValueKey('anchor-glow-details.gymWeight')),
      findsOneWidget,
    );

    // The form scrolled down to it, so back is off screen.
    GoRouter.of(tester.element(find.byType(ProfileDetailsScreen))).pop();
    await tester.pumpAndSettle();
    expect(find.byType(SettingsSearchScreen), findsOneWidget);
    expect(find.widgetWithText(TextField, 'pounds'), findsOneWidget);

    // The pick is remembered, by id, for the empty field.
    await type(tester, '');
    expect(find.text('RECENT'), findsOneWidget);
    expect(find.text('Gym weights'), findsOneWidget);
  });

  testWidgets('nothing found offers Tell us, with the words filled in', (
    tester,
  ) async {
    await openSearch(tester);
    await type(tester, 'zqxv');

    expect(find.textContaining('Nothing in settings matches'), findsOneWidget);
    await tester.tap(find.text('Tell us what you looked for'));
    await tester.pumpAndSettle();

    expect(find.byType(SomethingOffSheet), findsOneWidget);
    expect(
      find.widgetWithText(TextField, 'Looked for in settings: zqxv'),
      findsOneWidget,
    );
  });

  testWidgets('an advanced setting with advanced tools off says why, and '
      'one tap turns them on', (tester) async {
    final backend = FakeBackend(settings: {'engine.someFactor': 1.5})
      ..settingMeta['engine.someFactor'] = {
        'title': 'Some engine factor',
        'category': 'HELP',
        'level': 'ADVANCED',
        'type': 'DECIMAL',
        'defaultValue': 1.5,
        'min': 1,
        'max': 3,
        'description': 'A made-up factor for this test (FR-SET-02)',
      };
    await openSearch(tester, backend: backend);
    await type(tester, 'engine factor');

    expect(find.text('NOT AVAILABLE RIGHT NOW'), findsOneWidget);
    expect(
      find.textContaining('Shows with Show advanced tools on'),
      findsOneWidget,
    );
    await tester.tap(find.text('Turn on'));
    await tester.pumpAndSettle();
    expect(find.text('NOT AVAILABLE RIGHT NOW'), findsNothing);

    await tester.tap(find.text('Some engine factor'));
    await tester.pumpAndSettle();
    expect(find.byType(SettingSheet), findsOneWidget);
    expect(find.text('A made-up factor for this test'), findsOneWidget);
    expect(find.text('Default: 1.5 · From 1 to 3'), findsOneWidget);
  });

  testWidgets('an everyday setting with no control is under More on its '
      'page, and its sheet saves it and goes back to the default', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend(settings: {'photos.keepFor': 'oneYear'})
      ..settingMeta['photos.keepFor'] = {
        'title': 'Keep photos for',
        'category': 'PRIVACY',
        'level': 'EVERYDAY',
        'type': 'CHOICE',
        'choices': ['forever', 'oneYear'],
        'defaultValue': 'forever',
      };
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.openSettingsCategory('Privacy & security');

    await tester.scrollUntilVisible(find.text('Keep photos for'), 200);
    expect(find.text('MORE'), findsOneWidget);
    expect(find.text('One year'), findsOneWidget);
    await tester.tap(find.text('Keep photos for'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Forever'));
    await tester.tap(find.text('Done'));
    await tester.pumpAndSettle();
    expect(backend.sentTo('PATCH /api/v1/settings').last.body, {
      'photos.keepFor': 'forever',
    });

    await tester.tap(find.text('Keep photos for'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Back to the default'));
    await tester.pumpAndSettle();
    expect(backend.sentTo('PATCH /api/v1/settings').last.body, {
      'photos.keepFor': null,
    });
  });

  testWidgets('a category page opened at a control scrolls to it and makes '
      'it glow', (tester) async {
    await tester.pumpApp(lockEnabled: true);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    unawaited(
      GoRouter.of(tester.element(find.byType(ProfileScreen)))
          .push(AppRoutes.settingsCategory('privacy', at: 'lockAfter')),
    );
    await tester.pumpAndSettle();

    expect(find.byKey(const ValueKey('anchor-glow-lockAfter')), findsOneWidget);
    expect(find.byKey(const ValueKey('anchor-glow-appLock')), findsNothing);
  });
}
