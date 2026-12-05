import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:relentless/api/api_providers.dart';
import 'package:relentless/app.dart';
import 'package:relentless/core/device_store.dart';
import 'package:relentless/core/view_cache.dart';
import 'package:relentless/features/log/log_queue.dart';
import 'package:relentless/features/shell/app_tab.dart';
import 'package:relentless/features/startup/splash_screen.dart';
import 'package:relentless/features/log/universal_input.dart';
import 'package:relentless/features/problems/something_off_tab.dart';
import 'package:relentless/core/device_timezone.dart';
import 'package:relentless/features/auth/account_scope.dart';
import 'package:relentless/features/auth/apple_sign_in.dart';
import 'package:relentless/features/auth/browser_sign_in.dart';
import 'package:relentless/features/auth/google_id_tokens.dart';
import 'package:relentless/features/auth/session.dart';
import 'package:relentless/features/auth/token_store.dart';
import 'package:relentless/features/key/device_key.dart';
import 'package:relentless/features/lock/device_auth.dart';
import 'package:relentless/features/reminders/notification_gateway.dart';
import 'package:relentless/features/startup/app_startup.dart';
import 'package:relentless/features/train/session_prompts.dart';
import 'package:relentless/features/train/set_timer_notice.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:shared_preferences_platform_interface/in_memory_shared_preferences_async.dart';
import 'package:shared_preferences_platform_interface/shared_preferences_async_platform_interface.dart';

import 'fake_backend.dart';
import 'fake_apple.dart';
import 'fake_browser.dart';
import 'fake_device_auth.dart';
import 'fake_google.dart';
import 'fake_notifications.dart';
import 'fake_session_prompts.dart';
import 'fake_set_timer_notice.dart';

/// The account a test is signed in to unless it says otherwise. Made up.
const testAccount = '00000000-0000-4000-8000-00000000000a';

/// An access token shaped like the server's, issued to [account]. Only its
/// subject is ever read on the phone; the signature is made up.
String fakeAccessToken({String account = testAccount, int serial = 0}) {
  String part(Map<String, Object?> json) =>
      base64Url.encode(utf8.encode(jsonEncode(json))).replaceAll('=', '');
  return '${part({'alg': 'none'})}.${part({'sub': account, 'n': serial})}.sig';
}

/// Tokens as if someone signed in a moment ago.
AuthTokens freshTokens({String? access, String refresh = 'refresh-0'}) {
  final now = DateTime.now();
  return AuthTokens(
    accessToken: access ?? fakeAccessToken(),
    accessExpiresAt: now.add(const Duration(minutes: 15)),
    refreshToken: refresh,
    refreshExpiresAt: now.add(const Duration(days: 30)),
  );
}

/// Sets up the phone's storage: the flags in shared preferences, and tokens
/// in secure storage when [signedIn].
Future<SharedPreferencesWithCache> phoneStorage({
  bool tourSeen = true,
  bool signedIn = true,
  bool consentsComplete = true,
  bool profileSetupDone = true,
}) async {
  FlutterSecureStorage.setMockInitialValues({
    if (signedIn) 'auth.tokens': jsonEncode(freshTokens().toJson()),
  });
  SharedPreferencesAsyncPlatform.instance =
      InMemorySharedPreferencesAsync.withData({
        if (tourSeen) DeviceKeys.tourSeen: true,
        if (consentsComplete) DeviceKeys.consentsComplete: true,
        if (profileSetupDone) DeviceKeys.profileSetupDone: true,
      });
  return SharedPreferencesWithCache.create(
    cacheOptions: const SharedPreferencesWithCacheOptions(
      allowList: DeviceKeys.all,
    ),
  );
}

/// The app's providers, wired to the fakes.
List<Override> fakeOverrides({
  required SharedPreferencesWithCache store,
  required FakeBackend backend,
  required FakeDeviceAuth deviceAuth,
  FakeNotificationGateway? notifications,
  FakeGoogleIdTokens? google,
  FakeBrowserSignIn? browser,
  FakeAppleSignIn? apple,
  FakeSessionPrompts? sessionPrompts,
  FakeSetTimerNotice? setTimer,
  Future<String>? startup,
}) => [
  googleIdTokensProvider.overrideWithValue(google ?? FakeGoogleIdTokens()),
  browserSignInProvider.overrideWithValue(browser ?? FakeBrowserSignIn()),
  appleSignInProvider.overrideWithValue(apple ?? FakeAppleSignIn()),
  deviceStoreProvider.overrideWithValue(store),
  viewCacheProvider.overrideWithValue(MemoryViewCache()),
  queuedPhotoStoreProvider.overrideWithValue(MemoryQueuedPhotoStore()),
  dioProvider.overrideWith(
    (ref) => withReachability(
      ref,
      buildDio(
          tokens: ref.watch(tokenStoreProvider),
          onSessionEnded: () => ref.read(sessionProvider.notifier).ended(),
          keys: ref.watch(deviceKeyStoreProvider),
          onLocked: () => ref.read(keyLockProvider.notifier).locked(),
          adapter: backend,
        )
        // Dio decodes large responses, such as a year of chart days, on a
        // background isolate, which never finishes under the test clock.
        ..transformer = SyncTransformer(),
    ),
  ),
  deviceAuthProvider.overrideWithValue(deviceAuth),
  notificationGatewayProvider.overrideWithValue(
    notifications ?? FakeNotificationGateway(),
  ),
  deviceTimezoneProvider.overrideWith((ref) async => 'Australia/Sydney'),
  sessionPromptsProvider.overrideWithValue(
    sessionPrompts ?? FakeSessionPrompts(),
  ),
  setTimerNoticeProvider.overrideWithValue(setTimer ?? FakeSetTimerNotice()),
  if (startup != null) appStartupProvider.overrideWith((ref) => startup),
];

extension AppHarness on WidgetTester {
  /// A 393 × 851 point phone screen at 2×, about the size of a Galaxy S phone.
  void usePhoneScreen() {
    view.physicalSize = const Size(786, 1702);
    view.devicePixelRatio = 2;
    addTearDown(view.reset);
  }

  /// Starts the whole app at the splash, against a fake backend.
  ///
  /// By default someone is signed in, has seen the tour, given every consent
  /// and filled in their profile, and the app lock is off. Settings →
  /// Advanced tools are off unless [advancedTools]. [profileSetupDone]
  /// is the phone's memory of the Quick profile step, when it differs from
  /// what the server has ([profileComplete]). Notifications are allowed, and
  /// nothing is scheduled yet. The floating type-or-talk button is off unless
  /// [universalInput], and so is the Something's off tab unless
  /// [somethingOffTab]. The real start-up runs, unless [startup] stands
  /// in for it. Pass the [store] from an earlier run to start the app again on
  /// the same phone.
  Future<FakeBackend> pumpApp({
    bool tourSeen = true,
    bool signedIn = true,
    bool consentsComplete = true,
    bool profileComplete = true,
    bool? profileSetupDone,
    bool lockEnabled = false,
    bool healthConnected = false,
    bool advancedTools = false,
    bool universalInput = false,
    bool somethingOffTab = false,
    FakeBackend? backend,
    FakeDeviceAuth? deviceAuth,
    FakeNotificationGateway? notifications,
    FakeGoogleIdTokens? google,
    FakeBrowserSignIn? browser,
    FakeAppleSignIn? apple,
    FakeSessionPrompts? sessionPrompts,
    FakeSetTimerNotice? setTimer,
    SharedPreferencesWithCache? store,
    Future<String>? startup,
    List<Override> overrides = const [],
  }) async {
    final fake =
        backend ??
        FakeBackend(
          consentsComplete: consentsComplete,
          profileComplete: profileComplete,
          lockEnabled: lockEnabled,
        );
    final phone =
        store ??
        await phoneStorage(
          tourSeen: tourSeen,
          signedIn: signedIn,
          consentsComplete: consentsComplete,
          profileSetupDone: profileSetupDone ?? profileComplete,
        );
    if (lockEnabled) await phone.setBool(DeviceKeys.appLockEnabled, true);
    if (advancedTools) await phone.setBool(DeviceKeys.advancedTools, true);
    if (healthConnected) {
      await phone.setBool(DeviceKeys.healthConnectConnected, true);
    }
    await pumpWidget(
      AccountScope(
        overrides:
            fakeOverrides(
              store: phone,
              backend: fake,
              deviceAuth: deviceAuth ?? FakeDeviceAuth(),
              notifications: notifications,
              google: google,
              browser: browser,
              apple: apple,
              sessionPrompts: sessionPrompts,
              setTimer: setTimer,
              startup: startup,
            )..addAll([
              // Off unless a test is about it, so other screens' finders and
              // goldens don't meet the floating button.
              universalInputEnabledProvider.overrideWithValue(universalInput),
              somethingOffTabEnabledProvider.overrideWithValue(somethingOffTab),
              ...overrides,
            ]),
        child: const RelentlessApp(),
      ),
    );
    return fake;
  }

  /// Taps the splash to skip it and waits for what comes next.
  /// Opens Profile from the avatar, then one category of settings by its
  /// name, such as 'Privacy & security' (FR-SET-10).
  Future<void> openSettingsCategory(String category) async {
    await tap(find.bySemanticsLabel('Profile'));
    await pumpAndSettle();
    await tap(find.text(category));
    await pumpAndSettle();
  }

  /// The tab whose screens show, whether or not the bar has a button for it.
  AppTab get currentTab =>
      AppTab.values[widget<StatefulNavigationShell>(
        find.byType(StatefulNavigationShell),
      ).currentIndex];

  /// Where the top screen is, pushed ones included.
  String get location =>
      GoRouter.of(element(find.byType(Navigator).last)).state.matchedLocation;

  /// Scrolls [target] to the middle of its list, clear of the bottom bar,
  /// then taps it.
  Future<void> tapCentred(Finder target) async {
    await Scrollable.ensureVisible(element(target), alignment: 0.5);
    await pump();
    await tap(target);
  }

  /// Goes to a place by its route, as a link in the app does. The Log and
  /// Trends tabs have no button in the bar (D51): Add opens Log, and Goals
  /// leads to the charts.
  Future<void> goTo(String location) async {
    GoRouter.of(element(find.byType(Navigator).last)).go(location);
    await settle();
  }

  Future<void> skipSplash() async {
    // Let start-up finish: it talks to the fake backend.
    await pump();
    // Only while it shows: the splash never replays, and a stray tap would
    // land on whatever card sits in the middle of the screen.
    if (any(find.byType(SplashScreen))) {
      await tapAt(
        view.physicalSize.center(Offset.zero) / view.devicePixelRatio,
      );
    }
    await settle();
  }

  /// Lets transitions finish. Unlike pumpAndSettle, this copes with screens
  /// that loop an animation, such as the welcome tour.
  Future<void> settle() async {
    for (var i = 0; i < 12; i++) {
      await pump(const Duration(milliseconds: 100));
    }
  }

  /// Scrolls the screen's list until [text] is built and visible, then taps it.
  Future<void> tapText(String text) async {
    final target = find.text(text);
    await scrollUntilVisible(
      target,
      120,
      scrollable: find.byType(Scrollable).last,
    );
    // Lay out at the new scroll position, so the tap lands on the target.
    await pump();
    await tap(target);
    await settle();
  }
}
