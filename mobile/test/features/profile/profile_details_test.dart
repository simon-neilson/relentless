import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/app.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/core/device_store.dart';
import 'package:relentless/features/consent/consent_screen.dart';
import 'package:relentless/features/setup/setup_kinds_screen.dart';
import 'package:relentless/features/profile/profile_details_screen.dart';
import 'package:relentless/features/settings/structure/category_screen.dart';
import 'package:relentless/features/shell/app_shell.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

const _patchMe = 'PATCH /api/v1/me';

void main() {
  final today = clockProvider.overrideWithValue(() => DateTime(2026, 11, 29));

  Object? sentProfile(FakeBackend backend) =>
      backend.sentTo(_patchMe).single.body;

  group('Quick profile in onboarding (FR-ACC-04)', () {
    testWidgets(
      'comes after consent, and saving it goes on to What do you do?',
      (tester) async {
        final backend = await tester.pumpApp(
          consentsComplete: false,
          profileComplete: false,
          overrides: [today],
        );
        await tester.skipSplash();
        expect(find.byType(ConsentScreen), findsOneWidget);
        for (final consent in [
          'Terms of use',
          'Privacy notice',
          'Store my health information',
          'Use AI coaching from Anthropic',
        ]) {
          await tester.tapText(consent);
        }
        await tester.tapText('Agree and continue');

        expect(find.byType(ProfileDetailsScreen), findsOneWidget);
        expect(find.text('About you'), findsOneWidget);
        // The name given at registration is already there.
        expect(find.text('Sam'), findsOneWidget);

        // The date picker opens 30 years back; OK takes that date.
        await tester.tap(find.bySemanticsLabel('Date of birth'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('OK'));
        await tester.settle();
        expect(find.text('29 Nov 1996'), findsOneWidget);
        await tester.tapText('Female');
        await tester.enterText(find.bySemanticsLabel('Height (cm)'), '178');
        await tester.tapText('Save and continue');

        // Then connecting devices (SPEC §7.4 step 6).
        expect(find.byType(SetupKindsScreen), findsOneWidget);
        expect(sentProfile(backend), {
          'preferredName': 'Sam',
          'units': 'METRIC',
          'dob': '1996-11-29',
          'sex': 'FEMALE',
          'heightCm': 178,
        });
      },
    );

    testWidgets('Skip for now goes on without saving, and is remembered', (
      tester,
    ) async {
      final backend = await tester.pumpApp(profileComplete: false);
      await tester.skipSplash();
      expect(find.byType(ProfileDetailsScreen), findsOneWidget);

      await tester.tapText('Skip for now');

      // Then connecting devices (SPEC §7.4 step 6).
      expect(find.byType(SetupKindsScreen), findsOneWidget);
      expect(backend.sentTo(_patchMe), isEmpty);
      final store = ProviderScope.containerOf(
        tester.element(find.byType(RelentlessApp)),
      ).read(deviceStoreProvider);
      expect(store.getBool(DeviceKeys.profileSetupDone), isTrue);
    });

    testWidgets('is not shown again on a phone that skipped it', (
      tester,
    ) async {
      await tester.pumpApp(profileComplete: false, profileSetupDone: true);
      await tester.skipSplash();

      expect(find.byType(AppShell), findsOneWidget);
    });

    testWidgets('is not shown when the server already has the profile', (
      tester,
    ) async {
      await tester.pumpApp(profileSetupDone: false);
      await tester.skipSplash();

      expect(find.byType(AppShell), findsOneWidget);
    });

    testWidgets('sends only what was filled in', (tester) async {
      final backend = await tester.pumpApp(profileComplete: false);
      await tester.skipSplash();

      await tester.enterText(
        find.bySemanticsLabel('What should your coach call you?'),
        '',
      );
      // Done on the keyboard, so the field no longer holds the list still.
      FocusManager.instance.primaryFocus?.unfocus();
      await tester.pumpAndSettle();
      await tester.tapText('Save and continue');

      // Then connecting devices (SPEC §7.4 step 6).
      expect(find.byType(SetupKindsScreen), findsOneWidget);
      expect(sentProfile(backend), {'units': 'METRIC'});
    });

    testWidgets('checks the height before calling the server', (tester) async {
      final backend = await tester.pumpApp(profileComplete: false);
      await tester.skipSplash();

      await tester.enterText(find.bySemanticsLabel('Height (cm)'), '30');
      await tester.tapText('Save and continue');
      expect(find.text('Enter a height between 50 and 272 cm'), findsOneWidget);
      expect(backend.sentTo(_patchMe), isEmpty);
      // Imperial only changes the height field, so it isn't offered to
      // someone who doesn't already have it.
      expect(find.text('Imperial'), findsNothing);
    });

    testWidgets('checks a height in feet and inches, for imperial units', (
      tester,
    ) async {
      final backend = FakeBackend(profileComplete: false)
        ..profile['units'] = 'IMPERIAL';
      await tester.pumpApp(backend: backend, profileComplete: false);
      await tester.skipSplash();

      await tester.enterText(find.bySemanticsLabel('Feet'), '9');
      await tester.enterText(find.bySemanticsLabel('Inches'), '0');
      await tester.tapText('Save and continue');
      expect(
        find.text('Enter a height between 1 ft 8 in and 8 ft 11 in'),
        findsOneWidget,
      );
      expect(backend.sentTo(_patchMe), isEmpty);

      await tester.enterText(find.bySemanticsLabel('Feet'), '5');
      await tester.enterText(find.bySemanticsLabel('Inches'), '10');
      await tester.tapText('Save and continue');
      // Then connecting devices (SPEC §7.4 step 6).
      expect(find.byType(SetupKindsScreen), findsOneWidget);
      expect(sentProfile(backend), {
        'preferredName': 'Sam',
        'units': 'IMPERIAL',
        'heightCm': 177.8,
      });
    });

    testWidgets("shows the server's reason when saving fails", (tester) async {
      final backend = await tester.pumpApp(profileComplete: false);
      backend.handlers[_patchMe] = (_) => FakeBackend.problem(
        400,
        'Some fields are invalid.',
        errors: [
          {'field': 'heightCm', 'message': 'must be at least 50.0'},
        ],
      );
      await tester.skipSplash();

      await tester.enterText(find.bySemanticsLabel('Height (cm)'), '60');
      await tester.tapText('Save and continue');

      expect(find.byType(ProfileDetailsScreen), findsOneWidget);
      expect(find.text('must be at least 50.0'), findsOneWidget);
      expect(find.text('Some fields are invalid.'), findsOneWidget);
    });

    testWidgets('can be skipped when the profile will not load', (
      tester,
    ) async {
      final backend = FakeBackend(profileComplete: false);
      backend.handlers['GET /api/v1/me'] = (_) =>
          FakeBackend.problem(503, 'Relentless is busy. Try again soon.');
      await tester.pumpApp(backend: backend, profileSetupDone: false);
      await tester.skipSplash();

      expect(find.text('Relentless is busy. Try again soon.'), findsOneWidget);
      expect(find.text('Try again'), findsOneWidget);
      await tester.tapText('Skip for now');

      // Then connecting devices (SPEC §7.4 step 6).
      expect(find.byType(SetupKindsScreen), findsOneWidget);
    });
  });

  group('Your details, from Profile (FR-ACC-04)', () {
    Future<FakeBackend> openDetails(
      WidgetTester tester, {
      String units = 'METRIC',
    }) async {
      final backend = FakeBackend()..profile['units'] = units;
      await tester.pumpApp(backend: backend);
      await tester.skipSplash();
      await tester.tap(find.bySemanticsLabel('Profile'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Your details'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('About you'));
      await tester.pumpAndSettle();
      expect(find.byType(ProfileDetailsScreen), findsOneWidget);
      return backend;
    }

    testWidgets('shows what the server has, with no way to skip', (
      tester,
    ) async {
      await openDetails(tester);

      expect(find.text('Sam'), findsOneWidget);
      expect(find.text('15 Jun 1990'), findsOneWidget);
      expect(find.text('170.5'), findsOneWidget);
      expect(find.text('Skip for now'), findsNothing);
    });

    testWidgets('switching units shows the same height in feet and inches', (
      tester,
    ) async {
      final backend = await openDetails(tester, units: 'IMPERIAL');
      expect(find.text('5'), findsOneWidget);
      expect(find.text('7'), findsOneWidget);

      await tester.tapText('Metric');
      expect(find.text('170.5'), findsOneWidget);

      // Saved untouched, the height stays exactly as it was.
      await tester.tapText('Save');
      expect(find.byType(SettingsCategoryScreen), findsOneWidget);
      expect(find.byType(ProfileDetailsScreen), findsNothing);
      expect(sentProfile(backend), {
        'preferredName': 'Sam',
        'units': 'METRIC',
        'dob': '1990-06-15',
        'sex': 'FEMALE',
        'heightCm': 170.5,
      });
    });

    testWidgets('changing a detail saves it and goes back to Profile', (
      tester,
    ) async {
      final backend = await openDetails(tester);

      await tester.tapText('Male');
      await tester.enterText(find.bySemanticsLabel('Height (cm)'), '181.5');
      await tester.tapText('Save');

      expect(find.byType(SettingsCategoryScreen), findsOneWidget);
      expect(backend.profile['sex'], 'MALE');
      expect(backend.profile['heightCm'], 181.5);
    });

    testWidgets('body weight can be in lb, sent only when changed', (
      tester,
    ) async {
      final backend = await openDetails(tester);

      final lb = find.descendant(
        of: find.byKey(const ValueKey('bodyWeightUnit')),
        matching: find.text('lb'),
      );
      await tester.ensureVisible(lb);
      await tester.pumpAndSettle();
      await tester.tap(lb);
      await tester.pumpAndSettle();
      await tester.tapText('Save');

      expect(sentProfile(backend), containsPair('bodyWeightUnit', 'LB'));
      expect(sentProfile(backend), isNot(contains('gymWeightUnit')));
    });
  });
}
