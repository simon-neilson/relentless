import 'dart:async';

import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:relentless/features/auth/browser_sign_in.dart';
import 'package:relentless/features/auth/demo_sheet.dart';
import 'package:relentless/features/auth/google_id_tokens.dart';
import 'package:relentless/features/auth/link_google_screen.dart';
import 'package:relentless/features/auth/register_screen.dart';
import 'package:relentless/features/auth/session.dart';
import 'package:relentless/features/auth/sign_in_screen.dart';
import 'package:relentless/features/consent/consent_screen.dart';
import 'package:relentless/features/shell/app_shell.dart';
import 'package:relentless/features/tour/tour_screen.dart';
import 'package:relentless/routing/app_routes.dart';
import 'package:relentless/ui/error_message.dart';
import 'package:relentless/ui/gradient_button.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_browser.dart';
import '../../helpers/fake_google.dart';

void main() {
  group('welcome tour (FR-ACC-08)', () {
    testWidgets('shows on the first launch, one step at a time', (
      tester,
    ) async {
      await tester.pumpApp(tourSeen: false, signedIn: false);
      await tester.skipSplash();

      expect(find.byType(TourScreen), findsOneWidget);
      expect(find.text('Welcome to Relentless'), findsOneWidget);
      expect(find.bySemanticsLabel('Step 1 of 10'), findsOneWidget);

      // Goals, how they're going and devices first, then the depth (D81).
      for (final (i, title) in [
        'Start with what you want',
        'Are you getting there?',
        'Your devices do the rest',
        'Every set, without the fuss',
        'Log from your wrist',
        'Food, if you want it',
        'A coach that knows your numbers',
        'Your week, as a story',
        'Your data stays yours',
      ].indexed) {
        await tester.tap(find.text('Next'));
        await tester.settle();
        expect(find.text(title), findsOneWidget);
        expect(find.bySemanticsLabel('Step ${i + 2} of 10'), findsOneWidget);
      }

      await tester.tap(find.text('Back'));
      await tester.settle();
      expect(find.text('Your week, as a story'), findsOneWidget);
    });

    testWidgets('ends with Get started and a sign-in link', (tester) async {
      await tester.pumpApp(tourSeen: false, signedIn: false);
      await tester.skipSplash();

      // Every step is on now.
      for (var i = 0; i < 9; i++) {
        await tester.tap(find.text('Next'));
        await tester.settle();
      }
      expect(find.text('Get started'), findsOneWidget);
      expect(find.text('I already have an account'), findsOneWidget);
      expect(find.text('Try a demo first'), findsOneWidget);
    });

    testWidgets('Try a demo first opens the demo profiles at sign-in', (
      tester,
    ) async {
      await tester.pumpApp(tourSeen: false, signedIn: false);
      await tester.skipSplash();
      for (var i = 0; i < 9; i++) {
        await tester.tap(find.text('Next'));
        await tester.settle();
      }

      await tester.tap(find.text('Try a demo first'));
      await tester.settle();

      expect(find.byType(SignInScreen), findsOneWidget);
      expect(find.byType(TourScreen), findsNothing);
      expect(find.text('Made-up person'), findsOneWidget);
    });

    testWidgets(
      'Get started goes to registration, and the tour is not shown again',
      (tester) async {
        await tester.pumpApp(tourSeen: false, signedIn: false);
        await tester.skipSplash();
        for (var i = 0; i < 9; i++) {
          await tester.tap(find.text('Next'));
          await tester.settle();
        }

        await tester.tap(find.text('Get started'));
        await tester.settle();

        expect(find.byType(RegisterScreen), findsOneWidget);
        await tester.tap(find.text('Already have an account? Sign in'));
        await tester.settle();
        expect(find.byType(SignInScreen), findsOneWidget);
        expect(find.byType(TourScreen), findsNothing);
      },
    );

    testWidgets('Skip ends it at once, from any step', (tester) async {
      await tester.pumpApp(tourSeen: false, signedIn: false);
      await tester.skipSplash();

      await tester.tap(find.text('Skip'));
      await tester.settle();

      expect(find.byType(RegisterScreen), findsOneWidget);
    });

    testWidgets('the first step has a Sign in link for returning users', (
      tester,
    ) async {
      await tester.pumpApp(tourSeen: false, signedIn: false);
      await tester.skipSplash();

      await tester.tap(find.text('Sign in'));
      await tester.settle();

      expect(find.byType(SignInScreen), findsOneWidget);
    });

    testWidgets('makes no network calls', (tester) async {
      final backend = await tester.pumpApp(tourSeen: false, signedIn: false);
      await tester.skipSplash();
      backend.requests.clear();

      await tester.tap(find.text('Next'));
      await tester.settle();
      await tester.tap(find.text('Back'));
      await tester.settle();

      expect(backend.requests, isEmpty);
    });
  });

  group('sign-in with Microsoft or Apple (D59)', () {
    testWidgets('their buttons show only once the server has them set up', (
      tester,
    ) async {
      await tester.pumpApp(signedIn: false);
      await tester.skipSplash();
      await tester.pumpAndSettle();

      expect(find.text('Continue with Microsoft'), findsNothing);
      expect(find.text('Continue with Apple'), findsNothing);
    });

    testWidgets('signing in with Microsoft hands in the browser\'s ticket', (
      tester,
    ) async {
      final browser = FakeBrowserSignIn();
      final backend = await tester.pumpApp(
        signedIn: false,
        browser: browser,
        backend: FakeBackend(
          microsoftAvailable: true,
          appleInBrowserAvailable: true,
        ),
      );
      await tester.skipSplash();
      await tester.pumpAndSettle();
      expect(find.text('Continue with Apple'), findsOneWidget);

      await tester.tap(find.text('Continue with Microsoft'));
      await tester.pumpAndSettle();

      expect(browser.asked, [BrowserProvider.microsoft]);
      final sent =
          backend.sentTo('POST /api/v1/auth/browser/sign-in').single.body!
              as Map;
      expect(sent['ticket'], FakeBrowserSignIn.goodTicket);
      expect(sent['verifier'], FakeBrowserSignIn.verifier);
      expect(sent['timezone'], 'Australia/Sydney');
      expect(find.byType(SignInScreen), findsNothing);
    });

    testWidgets('cancelling in the browser says nothing', (tester) async {
      final browser = FakeBrowserSignIn()
        ..failure = BrowserSignInFailure.canceled;
      final backend = await tester.pumpApp(
        signedIn: false,
        browser: browser,
        backend: FakeBackend(microsoftAvailable: true),
      );
      await tester.skipSplash();
      await tester.pumpAndSettle();

      await tester.tap(find.text('Continue with Microsoft'));
      await tester.pumpAndSettle();

      expect(find.byType(SignInScreen), findsOneWidget);
      expect(find.byType(ErrorMessage), findsNothing);
      expect(backend.sentTo('POST /api/v1/auth/browser/sign-in'), isEmpty);
    });
  });

  group('sign-in with Google (FR-ACC-01, FR-ACC-02)', () {
    testWidgets('a phone that has seen the tour opens at sign-in', (
      tester,
    ) async {
      await tester.pumpApp(signedIn: false);
      await tester.skipSplash();

      expect(find.byType(SignInScreen), findsOneWidget);
      expect(find.text('Continue with Google'), findsOneWidget);
      expect(find.bySemanticsLabel('Password'), findsNothing);
    });

    testWidgets('Try a demo opens a made-up person with no password', (
      tester,
    ) async {
      final backend = await tester.pumpApp(signedIn: false);
      await tester.skipSplash();

      await tester.tap(find.text('Try a demo, no sign-in needed'));
      await tester.settle();
      expect(find.text('Made-up person'), findsOneWidget);
      await tester.tap(find.text('Made-up person'));
      await tester.settle();

      expect(find.byType(SignInScreen), findsNothing);
      expect(
        backend.requests.map((r) => r.key),
        contains('POST /api/v1/auth/demo'),
      );
      expect(
        find.text(
          'Demo account. A made-up person, shared by everyone who opens it.',
        ),
        findsOneWidget,
      );
    });

    testWidgets('a demo slow to open says why it is waiting', (tester) async {
      final backend = FakeBackend();
      final built = Completer<void>();
      final served = backend.handlers['POST /api/v1/auth/demo']!;
      backend.slowHandlers['POST /api/v1/auth/demo'] = (request) async {
        await built.future;
        return served(request);
      };
      await tester.pumpApp(backend: backend, signedIn: false);
      await tester.skipSplash();

      await tester.tap(find.text('Try a demo, no sign-in needed'));
      await tester.settle();
      await tester.tap(find.text('Made-up person'));
      await tester.pump(const Duration(seconds: 1));
      expect(find.textContaining('Getting Made-up person'), findsNothing);

      await tester.pump(demoSlowAfter);
      expect(
        find.textContaining("Getting Made-up person's data ready"),
        findsOneWidget,
      );

      built.complete();
      await tester.settle();
      expect(find.byType(SignInScreen), findsNothing);
    });

    testWidgets(
      'a demo never asks to link Google, and hides what it can\'t do',
      (tester) async {
        tester.usePhoneScreen();
        // An account with no sign-in of its own, as a demo is.
        final backend = FakeBackend(googleLinked: false);
        await tester.pumpApp(signedIn: false, backend: backend);
        await tester.skipSplash();

        await tester.tap(find.text('Try a demo, no sign-in needed'));
        await tester.settle();
        await tester.tap(find.text('Made-up person'));
        await tester.settle();
        expect(find.byType(LinkGoogleScreen), findsNothing);
        expect(find.byType(AppShell), findsOneWidget);

        final router = GoRouter.of(tester.element(find.byType(AppShell)));
        router.go(AppRoutes.settingsCategory('devices'));
        await tester.settle();
        expect(find.text('Health Connect'), findsNothing);
        router.go(AppRoutes.settingsCategory('privacy'));
        await tester.settle();
        expect(find.text('Signed-in devices'), findsNothing);

        for (final route in [
          AppRoutes.linkGoogle,
          AppRoutes.healthConnect,
          AppRoutes.ownAi,
          AppRoutes.bodyPhotos,
        ]) {
          router.go(route);
          await tester.settle();
          expect(
            router.routerDelegate.currentConfiguration.uri.path,
            AppRoutes.today,
            reason: route,
          );
        }
      },
    );

    testWidgets('the terms and privacy notice can be read before agreeing', (
      tester,
    ) async {
      await tester.pumpApp(consentsComplete: false);
      await tester.skipSplash();
      expect(find.byType(ConsentScreen), findsOneWidget);

      await tester.tap(find.text('Read in full').first);
      await tester.pumpAndSettle();
      expect(find.text('It\'s a coach, not a doctor'), findsOneWidget);
      await tester.tapText('Close');

      await tester.tap(find.text('Read in full').last);
      await tester.pumpAndSettle();
      expect(find.text('AI processing outside Australia'), findsOneWidget);
    });

    testWidgets(
      'signing in goes to consent, then to Today once all four are given',
      (tester) async {
        final backend = await tester.pumpApp(
          signedIn: false,
          consentsComplete: false,
        );
        await tester.skipSplash();

        await tester.tap(find.text('Continue with Google'));
        await tester.pumpAndSettle();
        expect(find.byType(ConsentScreen), findsOneWidget);
        final sent =
            backend.sentTo('POST /api/v1/auth/google').single.body! as Map;
        expect(sent['idToken'], FakeBackend.goodGoogleToken);
        expect(sent['timezone'], 'Australia/Sydney');
        expect(sent.containsKey('inviteCode'), isFalse);

        for (final consent in [
          'Terms of use',
          'Privacy notice',
          'Store my health information',
          'Use AI coaching from Anthropic',
        ]) {
          await tester.tapText(consent);
        }
        await tester.tapText('Agree and continue');

        expect(find.byType(AppShell), findsOneWidget);
        final decisions =
            (backend.sentTo('POST /api/v1/me/consents').single.body!
                    as Map)['decisions']
                as List;
        expect(decisions, [
          for (final kind in [
            'TERMS',
            'PRIVACY',
            'HEALTH_DATA',
            'AI_PROCESSING',
          ])
            {'action': 'GRANT', 'kind': kind, 'version': 1},
        ]);
      },
    );

    testWidgets(
      'a Google account with no Relentless account is offered registration',
      (tester) async {
        await tester.pumpApp(
          signedIn: false,
          backend: FakeBackend(googleAccountKnown: false),
        );
        await tester.skipSplash();

        await tester.tap(find.text('Continue with Google'));
        await tester.pumpAndSettle();

        expect(
          find.textContaining('No account uses this Google account yet'),
          findsOneWidget,
        );
        await tester.tap(find.text('Create an account with an invite code'));
        await tester.settle();
        expect(find.byType(RegisterScreen), findsOneWidget);
      },
    );

    testWidgets('closing the account picker just stays here', (tester) async {
      final google = FakeGoogleIdTokens()
        ..failure = GoogleSignInFailure.canceled;
      final backend = await tester.pumpApp(signedIn: false, google: google);
      await tester.skipSplash();

      await tester.tap(find.text('Continue with Google'));
      await tester.pumpAndSettle();

      expect(find.byType(SignInScreen), findsOneWidget);
      expect(find.byType(ErrorMessage), findsNothing);
      expect(backend.sentTo('POST /api/v1/auth/google'), isEmpty);
    });

    testWidgets('a build without Google sign-in says so', (tester) async {
      await tester.pumpApp(
        signedIn: false,
        google: FakeGoogleIdTokens(available: false),
      );
      await tester.skipSplash();

      expect(
        find.text("Google sign-in isn't set up in this build yet."),
        findsOneWidget,
      );
    });
  });

  group('staying signed in (FR-ACC-02)', () {
    testWidgets('a phone whose session lapsed signs back in with Google, '
        'without asking', (tester) async {
      final google = FakeGoogleIdTokens()
        ..silentToken = FakeBackend.goodGoogleToken;
      final backend = await tester.pumpApp(signedIn: false, google: google);
      await tester.skipSplash();
      await tester.pumpAndSettle();

      expect(find.byType(AppShell), findsOneWidget);
      expect(google.asked, 0);
      expect(backend.sentTo('POST /api/v1/auth/google'), hasLength(1));
    });

    testWidgets('a session the server ends is picked up again with Google', (
      tester,
    ) async {
      final google = FakeGoogleIdTokens()
        ..silentToken = FakeBackend.goodGoogleToken;
      final backend = await tester.pumpApp(google: google);
      await tester.skipSplash();
      await tester.pumpAndSettle();
      expect(find.byType(AppShell), findsOneWidget);

      // The access token lapses and the server refuses the refresh token.
      backend.handlers['POST /api/v1/auth/refresh'] = (_) =>
          FakeBackend.problem(401, 'Sign in again.');
      final container = ProviderScope.containerOf(
        tester.element(find.byType(AppShell)),
      );
      container.read(sessionProvider.notifier).ended();
      await tester.pumpAndSettle();

      expect(find.byType(AppShell), findsOneWidget);
      expect(find.byType(SignInScreen), findsNothing);
      expect(google.forgotten, 0);
      expect(backend.sentTo('POST /api/v1/auth/google'), hasLength(1));
    });

    testWidgets('without a Google account to use, sign-in is shown', (
      tester,
    ) async {
      await tester.pumpApp(signedIn: false);
      await tester.skipSplash();
      await tester.pumpAndSettle();

      expect(find.byType(SignInScreen), findsOneWidget);
    });
  });

  group('accounts made before Google sign-in (FR-ACC-01)', () {
    Future<FakeBackend> openPasswordSignIn(WidgetTester tester) async {
      final backend = await tester.pumpApp(
        signedIn: false,
        backend: FakeBackend(googleLinked: false, googleAccountKnown: false),
      );
      await tester.skipSplash();
      // The password is offered only once Google finds no account.
      const usePassword =
          'Made your account before Google sign-in? Use your password';
      expect(find.text(usePassword), findsNothing);
      await tester.tap(find.text('Continue with Google'));
      await tester.settle();
      await tester.tap(find.text(usePassword));
      await tester.settle();
      backend.googleAccountKnown = true;
      return backend;
    }

    testWidgets("shows the server's reason when sign-in fails", (tester) async {
      await openPasswordSignIn(tester);

      await tester.enterText(
        find.bySemanticsLabel('Email'),
        'someone@example.test',
      );
      await tester.enterText(
        find.bySemanticsLabel('Password'),
        'not-the-password',
      );
      await tester.tap(find.text('Sign in').last);
      await tester.pumpAndSettle();

      expect(find.text('The email or password is incorrect.'), findsOneWidget);
      expect(find.byType(SignInScreen), findsOneWidget);
    });

    testWidgets('checks the fields before calling the server', (tester) async {
      final backend = await openPasswordSignIn(tester);

      await tester.tap(find.text('Sign in').last);
      await tester.pumpAndSettle();

      expect(find.text('Enter your email address'), findsOneWidget);
      expect(backend.sentTo('POST /api/v1/auth/login'), isEmpty);
    });

    testWidgets('signing in with the password asks to link Google, once', (
      tester,
    ) async {
      final backend = await openPasswordSignIn(tester);

      await tester.enterText(
        find.bySemanticsLabel('Email'),
        'someone@example.test',
      );
      await tester.enterText(
        find.bySemanticsLabel('Password'),
        FakeBackend.goodPassword,
      );
      await tester.tap(find.text('Sign in').last);
      await tester.pumpAndSettle();
      expect(find.byType(LinkGoogleScreen), findsOneWidget);

      await tester.tap(find.text('Link Google account'));
      await tester.pumpAndSettle();

      expect(find.byType(AppShell), findsOneWidget);
      expect(
        (backend.sentTo('POST /api/v1/auth/google/link').single.body!
            as Map)['idToken'],
        FakeBackend.goodGoogleToken,
      );
      expect(backend.googleLinked, isTrue);
    });

    testWidgets('someone already signed in is asked to link at start-up', (
      tester,
    ) async {
      await tester.pumpApp(backend: FakeBackend(googleLinked: false));
      await tester.skipSplash();
      await tester.pumpAndSettle();

      expect(find.byType(LinkGoogleScreen), findsOneWidget);

      await tester.tap(find.text('Not now'));
      await tester.pumpAndSettle();
      expect(find.byType(AppShell), findsOneWidget);
    });

    testWidgets('a linked account is never asked', (tester) async {
      final backend = await tester.pumpApp();
      await tester.skipSplash();
      await tester.pumpAndSettle();

      expect(find.byType(AppShell), findsOneWidget);
      expect(backend.sentTo('GET /api/v1/auth/methods'), isNotEmpty);
    });
  });

  group('registration (FR-ACC-01)', () {
    Future<void> fillIn(
      WidgetTester tester, {
      required String inviteCode,
    }) async {
      await tester.enterText(find.bySemanticsLabel('Invite code'), inviteCode);
      await tester.tapText('Continue with Google');
    }

    testWidgets(
      'sends the invite code, the Google token and the phone’s timezone, then asks for consent',
      (tester) async {
        final backend = await tester.pumpApp(
          tourSeen: false,
          signedIn: false,
          consentsComplete: false,
          backend: FakeBackend(
            googleAccountKnown: false,
            consentsComplete: false,
          ),
        );
        await tester.skipSplash();
        await tester.tap(find.text('Skip'));
        await tester.pumpAndSettle();

        await fillIn(tester, inviteCode: FakeBackend.goodInviteCode);

        expect(find.byType(ConsentScreen), findsOneWidget);
        final sent =
            backend.sentTo('POST /api/v1/auth/google').single.body! as Map;
        expect(sent['inviteCode'], FakeBackend.goodInviteCode);
        expect(sent['idToken'], FakeBackend.goodGoogleToken);
        expect(sent['timezone'], 'Australia/Sydney');
        expect(sent.containsKey('preferredName'), isFalse);
      },
    );

    testWidgets('a bad invite code keeps you here with the reason', (
      tester,
    ) async {
      await tester.pumpApp(
        tourSeen: false,
        signedIn: false,
        backend: FakeBackend(googleAccountKnown: false),
      );
      await tester.skipSplash();
      await tester.tap(find.text('Skip'));
      await tester.settle();

      await fillIn(tester, inviteCode: 'NOT-A-CODE');

      expect(
        find.text('The invite code is invalid or has expired.'),
        findsOneWidget,
      );
      expect(find.byType(RegisterScreen), findsOneWidget);
    });

    testWidgets('needs the invite code before asking Google', (tester) async {
      final google = FakeGoogleIdTokens();
      await tester.pumpApp(tourSeen: false, signedIn: false, google: google);
      await tester.skipSplash();
      await tester.tap(find.text('Skip'));
      await tester.settle();

      await tester.tapText('Continue with Google');

      expect(find.text('Enter your invite code'), findsOneWidget);
      expect(google.asked, 0);
    });
  });

  testWidgets('consent waits until all four are ticked', (tester) async {
    await tester.pumpApp(consentsComplete: false);
    await tester.skipSplash();
    expect(find.byType(ConsentScreen), findsOneWidget);

    await tester.scrollUntilVisible(
      find.text('Agree and continue'),
      120,
      scrollable: find.byType(Scrollable).last,
    );
    GradientButton agree() => tester.widget(find.byType(GradientButton));
    expect(agree().onPressed, isNull);

    await tester.tapText('Terms of use');
    expect(agree().onPressed, isNull);
  });
}
