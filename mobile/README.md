# Relentless app

The Flutter app for Relentless (see [the spec](../docs/SPEC.md), §8.2). Android only for now, built on the stable channel.

## What's here (M2)

| Folder | What it holds | Spec |
|---|---|---|
| `lib/theme/` | The Midnight Glass theme. `tokens.g.dart` is generated from [`docs/design/tokens.json`](../docs/design/tokens.json) | §7.1, D18 |
| `lib/ui/` | Design-system widgets: `GlassCard`, `GradientText`, `BrandRing`, `BrandMark`, `Wordmark`, `BottomNav`, `SectionLabel`, `EnergyRing`, `StatLine`, `MacroBar`, `MetricTile`, `Segmented`, `LegendChip` | [DESIGN.md](../docs/design/DESIGN.md) §6 |
| `lib/features/startup/` | The animated splash, and the start-up work it hides | NFR-UX-07 |
| `lib/features/shell/` | The five tabs and the bottom bar. The tabs are placeholders until their milestones | §7.3 |
| `lib/features/profile/` | Profile, opened from the avatar, and the Quick profile: onboarding's step 5, and "Your details" afterwards | §7.3, FR-ACC-04 |
| `lib/routing/` | Routes ([go_router](https://pub.dev/packages/go_router)) | §8.2 |
| `lib/l10n/` | All the app's copy, in `app_en.arb` | FR-ACC-08 |
| `lib/api/` | The API client generated from the backend's OpenAPI spec, with Dio, the token refresh and error handling | §8.2, §8.5 |
| `lib/features/tour/` | The welcome tour. Each step can be switched off in `tour_steps.dart`; all are on | FR-ACC-08, FR-ACC-09 |
| `lib/features/auth/` | Registration with an invite code, sign-in and sign-out, and the tokens in secure storage | FR-ACC-01, FR-ACC-02 |
| `lib/features/consent/` | The four first-run consents | FR-ACC-03 |
| `lib/features/privacy/` | Data & privacy: the consents on record and withdrawing them, the data export, and deleting the account | FR-DATA-01, FR-DATA-03, FR-DATA-04 |
| `lib/features/lock/` | The biometric app lock | FR-ACC-07 |
| `lib/features/settings/` | Settings: the app lock, reminders, the tour again, sign out | FR-SET-01 |
| `lib/features/reminders/` | Reminders scheduled on the phone: the morning briefing, the evening nudge, measurements you take by hand and days with nothing logged, your own reminders and quiet hours, the notification and exact-alarm permissions, and rescheduling after a timezone change or a restart | FR-NOT-01 to FR-NOT-04 |
| `lib/features/coaching/` | The Coach tab: today's briefing, written on the first open of the day and streamed in; Ask anything, with follow-ups; the weekly review; recent questions. Figures carry tappable references to the stats behind them, and medical alerts come first. Streams come from the backend over Server-Sent Events (`coach_stream.dart`) | FR-COACH-01, FR-COACH-04 to FR-COACH-08, NFR-UX-02 |
| `lib/features/coach/` | Your coach: context sections, the guided interview, uploads, derived targets and refresh suggestions. Parts still being finished sit behind switches in `coach_features.dart` | §4.2, §4.3 |
| `lib/features/health_connect/` | The M2 Health Connect probe: which data types this phone shares, and how far back | §4.14, §13 |
| `lib/features/health_connect/sync/` | Health Connect sync: the phone's side of the data-type registry, the sync engine, background sync with WorkManager, syncing when the app opens, and Settings → Health Connect (connect, status, Sync now, types on and off, disconnect) | FR-DEV-01 to FR-DEV-09 |
| `lib/features/today/` | Today: the energy ring with energy in, active burn, Estimated BMR and balance; macros against targets; weight, waist and steps; the day's entries; swipe or arrows to change day | FR-TRD-01 |
| `lib/features/trends/` | Trends: the body and energy chart (toggle lines, pinch to zoom, unlogged days shaded, reconstructed days and new lows marked), headline figures, and a chart for any other metric | FR-TRD-02 to FR-TRD-05 |
| `lib/features/stats/` | Show the working, for any calculated figure, and number formatting | FR-TRD-06 |
| `lib/features/calculations/` | Advanced → Calculations: every engine setting with its description, a before-and-after preview of the body and energy chart, saving, and switching back to earlier settings | FR-ENG-01, FR-ENG-02, FR-ENG-04 |
| `lib/features/money/` | Money, when the person turns it on in Settings: the money month against the budget, money goals, spending by category against the usual month, accounts, the last 30 days of records, adding a typed record, and making or changing a budget; the Money panel on the Money session category's page, and Money in setup's What do you do? step | FR-MON-01, FR-MON-11, FR-MON-12, FR-MON-13 |

State is managed with [Riverpod](https://riverpod.dev), without code generation. Icons are [Lucide](https://lucide.dev): 24 px outlines with a 2 px stroke, as DESIGN.md §7 asks.

## Run it

You need Flutter 3.50 (stable) and the Android SDK. Plug in the phone with USB debugging on ([SETUP.md](../docs/SETUP.md) §4), then:

```bash
flutter run
```

The app talks to the deployed API on Cloud Run. To use a backend running on this Mac instead ([backend/README.md](../backend/README.md), on port 8081), from the Android emulator:

```bash
flutter run --dart-define=API_BASE_URL=http://10.0.2.2:8081
```

Debug builds allow plain HTTP to `10.0.2.2` and `localhost` only. Release builds are HTTPS only.

### A build for the phone

GitHub Actions builds the release APK (R8 on, 64-bit ARM, pointing at the deployed API) whenever a change to the app is merged, and replaces `relentless.apk` on the `latest-android` pre-release, which is where the phone downloads it ([SETUP.md](../docs/SETUP.md) §4). The workflow is `.github/workflows/android-apk.yml`. On a pull request that touches the Android build it builds without publishing.

The workflow runs `tool/build_phone_apk.sh`, which also works on a Mac (from the repo root; `--publish` to upload). Each build gets a higher versionCode.

#### Release signing

Android only updates an app in place when the new build is signed with the same key, so every published APK is signed with one release key. The Android APK workflow writes it from two repo secrets for the publishing step only. Pull request builds use a throwaway key made for the run, so pull request code never sees the real one. Without the key's variables, `tool/build_phone_apk.sh` signs with the machine's debug key and refuses `--publish`.

Setting up the key, once, on the Mac (needs a JDK for `keytool`, and `gh` signed in):

```bash
keytool -genkeypair -keystore relentless-release.p12 -storetype PKCS12 -alias relentless \
  -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Relentless"
base64 -i relentless-release.p12 | gh secret set RELENTLESS_KEYSTORE_BASE64 --repo simon-neilson/relentless
gh secret set RELENTLESS_KEYSTORE_PASSWORD --repo simon-neilson/relentless
```

`keytool` asks for a password twice, and the last command asks for it again. Keep `relentless-release.p12` and its password in a password manager, then delete the file from the Mac. If the key is lost, the next build won't install over the old one: the app has to be uninstalled once, which clears its settings on the phone. Each release's notes show the key's SHA-256 fingerprint.

The keep rules for R8 are in `android/app/proguard-rules.pro`; if a plugin starts calling Java by reflection or JNI, add its classes there.

### Build label (temporary)

While the owner tests phone builds from screenshots, every screen of a build from `tool/build_phone_apk.sh` shows a tiny, faint label in the bottom-right corner, over the system navigation area: the version and short commit SHA (with `+dirty` for uncommitted changes) on one line, the build time in UTC under them. It's only big enough to read from a full-resolution screenshot, takes no taps, and screen readers skip it. `flutter run` and the tests don't show it.

- **Switch it off:** change `SHOW_BUILD_LABEL:-true` to `SHOW_BUILD_LABEL:-false` in `tool/build_phone_apk.sh`, or set `SHOW_BUILD_LABEL=false` for one build.
- **Remove it:** delete `lib/core/build_info.dart` and its test, unwrap `BuildLabel(...)` in `lib/app.dart`'s `builder`, drop the four build-label `--dart-define`s and the lines above them in `tool/build_phone_apk.sh`, and delete this section.

### Testing tools (temporary)

Profile → Data & privacy → **Testing tools**: save a profile data set to a file, and load one into the account you're signed in to. Builds from `tool/build_phone_apk.sh` show it (`TESTING_TOOLS`, set `TESTING_TOOLS=false` to leave it out); `flutter run` and the tests don't unless asked. How it works and how to remove it: backend README, "Profile data set (temporary)".

### The Health Connect probe (M2)

Profile → **Health Connect probe**. Tap **Ask for access and run**, allow the types in Health Connect's screen (and history, if it asks), and the probe lists each type: shared or not, the oldest and newest record, the last week's count, and which app wrote them. **Copy results** puts a plain-text summary on the clipboard: dates, counts and app names, no health values. **Open Health Connect** goes to its settings, where you choose what Samsung Health shares ([SETUP.md](../docs/SETUP.md) §4).

The `health` plugin needs `compileSdk` 37, so the Android SDK needs platform 37 to build.

### Health Connect sync (M5)

Settings → **Health Connect**. **Connect** lists each data type that's on and why, then opens Health Connect's permission screen for just those, and asks for history and background reading. After that the app syncs when it opens or comes back to the front (at most every 5 minutes), and in the background every `sync.backgroundIntervalMinutes` through WorkManager, which Android may delay.

`HealthSync` (`sync/health_sync.dart`) does the work: the first sync of a type reads its history back to `sync.historyDays` (30 days without Health Connect's history permission), and later ones read only what changed since its changes token, which the server keeps. Steps, calories, distance and floors are sent as Health Connect's daily totals, never added up from records. Heart rate is summarised per day on the phone; raw samples go only for `sync.hrRawRetentionDays`. Each record carries a hash of its content as its version, so the server skips what hasn't changed. Tests run it against `FakeHealthSyncSource` (`test/helpers/fake_health_sync.dart`).

### The watch app

`android/wear` is the watch app (SPEC §4.27, §8.9): Kotlin and Compose for Wear OS, a Gradle build of its own beside the phone's. It has the phone's application id and is signed with the same key, which the Data Layer needs to join them. `tool/build_phone_apk.sh` builds it beside the phone's APK, and the Android APK workflow publishes it as `relentless-watch.apk`.

Its copy of the set-flow rules (moving on, rests, changes carried forward, reps to beat last time) and the phone's are tested against the same cases in `test/fixtures/set_flow/`: `set_flow_cases_test.dart` here, `SetFlowCasesTest` there. Change a rule on one side and its case, and the other side's test fails until it follows.

```sh
cd android/wear
ANDROID_HOME=<your Android SDK> ./gradlew testDebugUnitTest   # JVM tests, no emulator
ANDROID_HOME=<your Android SDK> ./gradlew assembleDebug       # build/outputs/apk/debug
```

Its screens have screenshot tests rendered on the JVM with Robolectric (`ScreensTest`). CI renders them, so a screen that crashes fails; `./gradlew recordRoborazziDebug` writes the pictures to `src/test/screenshots/` to look at. Its colours are the design tokens, which `tool/generate_design_tokens.dart` writes for the watch too.

The phone's link to it stays off behind the `watch.enabled` setting until its slices are done (FR-WATCH-12).

### The iPhone app (M10)

`ios/` is the same app for iPhone (SPEC §4.20, [docs/design/IPHONE.md](../docs/design/IPHONE.md)): iPhone only, iOS 17 or later, bundle ID `app.relentless`. It's built in slices before there's an iPhone to test on, so what can't be tested yet stays behind the `ios.preview` account setting (off; under Settings → Apps & devices with advanced tools on). Android is never changed by it.

- **Where it differs.** Through providers, never `Platform.isIOS` inside a feature: `deviceHubProvider` says which health hub the phone has (Apple Health on iPhone only with `ios.preview` on), and `iosPreviewProvider` the switch.
- **Keychain.** `secureStorage` keeps tokens and keys on this iPhone only, readable after the first unlock (FR-IOS-09). iOS keeps Keychain items when an app is deleted, so `clearKeychainOnFirstStart` empties them on the first start of an install.
- **Sign-in.** Sign in with Apple uses Apple's own sheet (`apple_sign_in.dart`), once the server has it set up (`/auth/providers` says `apple`); before that the button doesn't show. Google needs the iPhone's own OAuth client: build with `--dart-define=GOOGLE_IOS_CLIENT_ID=<id>` beside `GOOGLE_SERVER_CLIENT_ID`, and write `ios/Flutter/Google.xcconfig` (git ignores it) with `GOOGLE_REVERSED_CLIENT_ID = com.googleusercontent.apps.<the id's first part>`, the URL scheme Google's sheet returns to. Without them Google says it isn't set up, as on Android. Settings → Sign-in methods links Google, Apple or Microsoft to the account in use, on both platforms.
- **Apple Health.** `HealthKitSyncSource` is the sync engine's source on iPhone, so `HealthSync` runs unchanged. Swift (`ios/Runner/HealthKitChannel.swift`, channel `app.relentless/healthkit`) only reads: samples, anchored changes, Apple Health's own hourly and period totals, and the background wake-ups. The rules stay in Dart where the tests reach them (`test/features/iphone/apple_health_test.dart`, against a fake channel): sleep grouped per app into nights, fractions to percentages, glucose to mmol/L, a day's resting energy as its resting burn, and Apple Health's combined total as one more app for daily totals. When Apple Health has new data, Swift wakes a headless engine at `healthKitBackgroundSync` (in `background_sync.dart`) and gives it 25 seconds. Writing sessions back to Apple Health isn't built, so its switch is hidden on iPhone.
- **Platform channels.** `ios/Runner/PlatformChannels.swift` answers the channels `MainActivity.kt` answers on Android, so the Dart is the same: `secure_window` covers body photo screens in the app switcher and while the screen is recorded or shared (iOS can't block screenshots, and the consent says so), and `vibrate` plays the rest buzz through Core Haptics. "Rest done" is a time-sensitive notification. iOS asks for notifications when the first reminder or rest alert needs them, not at launch. Gallery picks on iPhone pass an `imageQuality`, so HEIC comes back as JPEG with its metadata.
- **CI.** The iPhone workflow (`.github/workflows/ios.yml`) builds it unsigned on GitHub's macOS runner for each pull request that changes the app. Signing and TestFlight come once there's an Apple Developer account (docs/SETUP.md §7).
- **On a Mac with Xcode:** `flutter build ios --debug --no-codesign`, or `flutter run` on a simulator. The first build runs `pod install`, which adds the Pods to the Xcode project; commit that once it's built on a Mac.
- **Icon and launch screen** come from `tool/gen_icons.sh` with the rest. The App Store refuses an icon with transparency, so `tool/flatten_png.dart` flattens it onto `bg.base`.

## How it fits together

- **Reminders.** Alarms set on the phone with flutter_local_notifications; nothing is pushed. Their settings live on the server (`reminders.*`), with a copy on the phone. `ReminderScheduler` keeps what it scheduled, and the timezone it used, in shared preferences, so `TimezoneChangedReceiver.kt` can move them to a new timezone from a headless engine (`remindersBackground` in `main.dart`) without the app open. The plugin's boot receiver puts them back after a restart. From Android 14, exact alarms need "Alarms & reminders" allowed; without it reminders are inexact and Settings says so. Notifications are `private` on the lock screen unless the user opts in to details. The measurement and unlogged-day reminders are worked out from the API (`ReminderFacts`) when the reminders are scheduled, and again when the app comes back after 30 minutes or on a new day; offline, the last ones scheduled are kept. Your own reminders and quiet hours come from `/api/v1/reminders` at the same times, and after any log or tick, with a copy on the phone. `planReminders` turns them into notifications: one daily if a reminder comes every day and none of it is quiet, otherwise one weekly for each day; what quiet hours hold comes when they end, as itself if it's the only one, else as one notification naming them all. Ids keep to 9100–9999: the built-ins keep 9101–9104 when daily, and every reminder has a block of 8 (`plannedId`).
- **Routing.** `lib/routing/app_router.dart` has every route and one redirect. Signed out, you see only the tour, sign-in and registration. Signed in without every consent, only the consent screen; then only the Quick profile, until it's saved or skipped. Screens never navigate after signing in or out: the redirect does it. Withdrawing health-data consent in Data & privacy brings the consent screen back; withdrawing AI processing doesn't, because the app keeps working without its AI features (FR-DATA-04).
- **Start-up.** The splash waits for `appStartupProvider`, which reads the tokens, checks consent and the profile with the API and wakes it from a cold start, all while the animation plays.
- **Tokens.** Access and refresh tokens live in secure storage: Android's Keystore, or the iPhone's Keychain. `AuthInterceptor` adds the access token to the calls the spec marks as secured, and renews it with the refresh token when it expires. Refresh tokens work once, so only one refresh runs at a time and other calls wait for it.
- **App lock.** It locks on a cold start, and when you come back after the timeout. The settings live on the server, with a copy on the phone so the lock works offline.

## Tests and checks

```bash
flutter analyze
```

```bash
flutter test
```

CI runs these and checks formatting and generated code (`.github/workflows/ci.yml`, job `mobile`). It builds a debug APK too, but only when the Android build changes (`android/`, `pubspec.yaml` or `pubspec.lock`), because that step takes about 9 minutes.

- **Widget tests** sit under `test/`, mirroring `lib/`. Most start the whole app against `FakeBackend` (`test/helpers/`), an in-process stand-in for the API, so the real routing, interceptors and generated client run. Its engine figures (`FakeStats`) are the real ones from the design canvas.
- **Recorded API answers.** `FakeBackend` takes the account, consents, settings, About you sections and checklists, and Today's layout, and `fake_training.dart` takes the next session, its preview and a started Push with two sets from what the real API answered for a made-up account (`test/fixtures/api/`, read through `test/helpers/recorded.dart`), not from hand-typed copies. The backend's `*PhoneFixturesIntegrationTest` classes record them, and fails when the API no longer answers as recorded; `tool/record_api_fixtures.sh` (from the repo root) records them again. `test/fakes/fake_backend_matches_api_test.dart` replays the recorded requests against `FakeBackend`, so the rules it still keeps itself (coverage scores, section versions, consents) can't drift from the server's; `test/features/train/overview_math_matches_api_test.dart` does the same for the phone's offline set maths (`OverviewMath.logSet`). `FakeLogBackend` takes its entries, library foods and measurement types from a recorded Log, and `test/fakes/fake_log_backend_matches_api_test.dart` replays that Log against it (day order, undo answers and conflicts, chip amounts). `FakeStats` keeps its own design-canvas figures, which the goldens show, but `test/fakes/fake_stats_matches_api_test.dart` checks each of its answers has the fields the API answered with over a made-up history, and no others. When you add a fake answer, record it rather than type it: add the requests to the backend test, record, and read them with `Recorded('<scenario>')`.
- **Golden tests** in `test/goldens/` render whole screens with the real fonts, as a phone would. They're rendered and checked on Linux, as in CI; other platforms anti-alias text slightly differently, so a Mac skips them. When you change how a screen looks on purpose, CI's golden tests fail and the run keeps a `goldens` artifact with the diffs and a fresh set of images. Check the diffs, then copy the new images into `test/goldens/images/` and commit them:

  ```bash
  gh run download <run-id> --name goldens --dir /tmp/goldens
  ```

  ```bash
  cp /tmp/goldens/goldens/images/*.png test/goldens/images/
  ```
- **Contract tests** in `contract_test/` run the generated client against the real API in the end-to-end stack (TEST-STRATEGY §5.3), so they're kept out of `test/`, where Flutter blocks real HTTP. CI runs them in the `image` job. Locally, start the API with the e2e profile (web/README.md, "Browser journeys"), then:

  ```bash
  E2E_BASE_URL=http://localhost:8080 flutter test contract_test
  ```

- **Complexity budget.** No function may go over CCN 15 or 100 lines of code unless [complexity_budget.txt](complexity_budget.txt) lists it, and a listed one may not grow ([tool/complexity_gate.py](../tool/complexity_gate.py), measured with lizard). When one fails, split the function: a long `build` into widgets, branchy logic into named pieces. The list only shrinks; `tool/complexity_gate.py mobile --update` takes off the lines of functions now within the limits. CI runs it, and so does `tool/check.sh` when lizard is installed (`pipx install lizard==1.26.1`).
- **What only a phone can check** (Health Connect, camera, notifications, voice) is on the phone checklist, [docs/PHONE-CHECKLIST.md](../docs/PHONE-CHECKLIST.md).

## Generated code

The tokens, icons and API client are checked in, and CI fails if they're out of date. The strings aren't checked in: they're generated on every `flutter pub get` and build.

- **Design tokens.** After changing `docs/design/tokens.json`:

  ```bash
  dart run tool/generate_design_tokens.dart
  ```

  This writes `lib/theme/tokens.g.dart` and the Android colours in `android/app/src/main/res/values/tokens_colors.xml`, which the launcher icon and system splash use.

- **App icon.** The launcher, splash and notification icons and their PNGs come from `tool/generate_icons.dart` and the mark's shape in `lib/ui/brand_geometry.dart` (DESIGN.md §9). After changing either, run this (it needs Chrome, to render the PNGs):

  ```bash
  tool/gen_icons.sh
  ```

- **Strings.** `lib/l10n/app_localizations*.dart` are generated from `lib/l10n/app_en.arb` and ignored by git, so parallel branches only conflict on the `.arb` file. `flutter pub get` and every build write them. After changing the `.arb` file, run `flutter gen-l10n`.

- **API client.** `lib/api/generated/` comes from the backend's committed spec, [`backend/openapi.json`](../backend/openapi.json), by [swagger_parser](https://pub.dev/packages/swagger_parser) (see `swagger_parser.yaml`). It's plain Dio calls and plain model classes, so there's no build_runner step. After the backend's API changes and its spec is updated:

  ```bash
  dart run swagger_parser
  ```

  The backend sends empty fields as `null`. Its spec marks the fields that can be (`@Schema(nullable = true)` on the Java record), so the generated models accept them. A response field that's null without being marked fails to parse, and `test/api/generated_models_test.dart` is where to pin that down.

## Fonts

Space Grotesk and Inter are bundled in `assets/fonts/` from [Google Fonts](https://github.com/google/fonts), under the SIL Open Font License (`OFL-*.txt`). They're variable fonts, so one file each covers every weight. Bundling them means the app fetches nothing at run time.
