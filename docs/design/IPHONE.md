# iPhone support: design

- Status: agreed, 2 December 2026 (D32 to D34, SPEC §14). There's no test iPhone yet, so only the server slices (2 and 3) and the unsigned CI build (part of 1) can go ahead; the rest waits for one. On 3 December the owner also held the app slices until the Android visual lift is done. Built: slice 2's server side (`/auth/apple`, linking, revoking on deletion) and slice 3 (Apple Health as a hub on the server). On 5 December the owner asked for the app slices to be built too, before there's an iPhone, with what can't be tested switched off behind `ios.preview`: slice 1 (the shell) and slice 2's app side (Apple's sheet on iPhone, Google's iOS client, Settings → Sign-in methods) are built. So is slice 5, the rest of the platform (§5). So is slice 4, Apple Health on the phone (§3, §4), reached only with `ios.preview` on; readings from several apps are settled on the server (D74). Still to check on a real iPhone: reminders at local time after a time zone change, and HEIC picks keeping the date taken.
- Spec: §4.20 (FR-IOS-01 to FR-IOS-11), FR-DEV-11, FR-DEV-12, FR-ACC-01, FR-PHOTO-09, §8.2, §8.4, §8.5, §11.3, §11.4, §12, M10 in §13.
- Shared with the web client: one API. The web client's design adds `X-Relentless-Client` and `/me/sessions` (§8.5); the iPhone app sends `ios/<version>` and lists its sessions there. Neither client has an endpoint of its own except sign-in.

This is how the iPhone app gets built. The spec says what it does; this says where the code goes and why.

## 1. Approach

The iPhone app is the same Flutter app in `mobile/`, with an `ios/` folder made by `flutter create --platforms ios`. Three rules keep it cheap to carry:

1. **Logic stays in Dart.** Swift only wraps what Flutter plugins can't reach, and does nothing clever, so the Linux test suite still covers the rules. Sleep grouping, the larger-wins choices and the mapping are Dart.
2. **One seam per platform difference.** The app already reaches the platform through interfaces that tests fake: `HealthSyncSource`, `BackgroundSyncScheduler`, `RestAlerts`, and the `secure_window` and `vibrate` channels. iOS gets its own implementation of each, picked by a provider on `defaultTargetPlatform`. No `Platform.isIOS` checks inside features.
3. **Half-built is switched off** (CLAUDE.md). Until M10 ends, the iOS build shows Apple Health only behind the `ios.preview` account setting (off by default); Sign in with Apple shows only once the server has it set up (`/auth/providers`), so a partial iPhone build never reaches anyone by accident. Android is untouched throughout.

Target: iOS 17 or later, iPhone only (`UIDeviceFamily` 1), bundle ID `app.relentless`. iOS 17 covers every iPhone from the XS on, and gives sleep stages and workout statistics without fallbacks.

## 2. Sign-in

### In the app

- **Google:** `google_sign_in` already supports iOS. It needs the iOS OAuth client ID (`GIDClientID`) and its reversed form as a URL scheme in `Info.plist`, and `serverClientId` set to the existing web client ID, so the ID token's audience is the one the API already checks. Built in from the repo variable `GOOGLE_OAUTH_IOS_CLIENT_ID` (not a secret).
- **Apple:** Apple's own sheet through `sign_in_with_apple`. The app makes a random nonce, sends its SHA-256 to Apple, and sends the raw nonce, the ID token and the authorisation code to the API.
- The sign-in screen on iPhone shows **Continue with Apple** above **Continue with Google**, as Apple's guidelines want them given equal standing.

### On the server

- `POST /auth/apple` {identityToken, authorizationCode, nonce, inviteCode?, givenName?} and `GET` / `POST /auth/apple/link`, mirroring the Google endpoints (ADR 0003): 403 needs an invite, linking by verified email except for private relay addresses, one Apple `sub` per account.
- `AppleIdTokenVerifier` beside the Google one: Apple's keys from `https://appleid.apple.com/auth/keys` (cached), RS256, issuer, audience `app.relentless`, expiry, and `nonce` equal to SHA-256 of the raw nonce.
- At the first Apple sign-in the server swaps the authorisation code for Apple's refresh token (`/auth/token`, with a client secret it signs with the Sign in with Apple key, ES256) and keeps it encrypted in `app_user.apple_refresh_token`. Deleting the account calls Apple's `/auth/revoke` with it, as Apple requires. If the swap fails, sign-in still works and deletion revokes nothing, logged without detail.
- Flyway `V{timestamp}__apple_sign_in.sql`: `apple_subject` (unique where not null) and `apple_refresh_token`.
- Configuration: `APPLE_TEAM_ID`, `APPLE_SIWA_KEY_ID` (repo variables) and the key itself from Secret Manager (`apple-siwa-key`), as `APPLE_SIWA_KEY` on Cloud Run. Unset, `/auth/apple` answers 503 and the app hides the button, like Google today. `APPLE_CLIENT_IDS` (default `app.relentless`) lists the audiences Apple ID tokens may have.
- Apple's refresh token is sealed with the server's own Cloud KMS key (`ServerSealer`), not the person's data key, so deleting the account can revoke it whether or not their key is unlocked (FR-KEY-01). It's bound to the account, so it won't open on another row.
- Deleting the account (`DELETE /me`) takes a fresh Apple ID token and its nonce (`appleIdentityToken`, `appleNonce`) beside `googleIdToken`. An account with both accepts either.
- Settings → **Sign-in methods** lists Google and Apple with Link or Linked, on both platforms. On Android, Apple shows as "Linked on iPhone" or isn't shown. Signed-in devices come from the web design's `/me/sessions` (FR-WEB-04).
- **Apple on the web** (FR-WEB-02, Should) needs an Apple **Services ID** for the web origin and its return URL. The server then accepts that Services ID as a second audience for Apple ID tokens. It's a step for the owner at the time, not part of M10.

## 3. Apple Health

### Reading

`HealthKitSyncSource implements HealthSyncSource`, so `HealthSync` (the engine that batches, retries and reports per type) runs unchanged.

| `HealthSyncSource` call | iOS implementation |
|---|---|
| `availability`, `requestRead`, `canRead` | `health` plugin. `canRead` can only say whether the sheet was shown (`getRequestStatusForAuthorization`), so the connect screen reports **Data found** or **Nothing yet** from a one-week read instead (FR-IOS-03) |
| `historyGranted`, `requestHistory`, `backgroundGranted`, `requestBackground` | Always true: iOS has no such permissions |
| `changesToken`, `changes` | Swift channel `app.relentless/healthkit`: `HKAnchoredObjectQuery` per HealthKit type. The anchor (`HKQueryAnchor`, archived to base64) is the change token. Returns added samples in the plugin's `HealthDataPoint` shape and the UUIDs of deleted ones |
| `read` | `health` plugin `getHealthDataPages` |
| `hourlyByApp` | `health` plugin interval statistics, which on iOS use `separateBySource`: one total per source per hour. Plus one more "app", Apple Health's combined total (the same query without sources), as the candidate in FR-DEV-11 |
| `total` | `health` plugin interval total |
| `revoke` | Not possible on iOS; the screen says to turn it off in the Health app |

As built (5 December 2026): every read goes through the one Swift channel rather than the `health` plugin, so all of them carry the app's bundle ID and the device's model and never a name, and the plugin's iOS mapping isn't a second place where units are decided. `availability` asks the channel whether Apple Health is on the device, and `hourlyByApp` is each app's own hourly totals worked out in Dart from the samples, plus Apple Health's combined total (`HKStatisticsCollectionQuery`) under the origin `com.apple.Health`.

Details that matter:

- **Ids and versions.** A HealthKit sample's UUID is its external id. Samples are never edited in place (an edit is a delete and an add), so the version is the sample's end time.
- **Registry keys.** The phone maps each registry key to its HealthKit types in `sync_types.dart` (a second list beside the Health Connect one). New keys: `heartRateVariabilitySdnn` and `waist`, in `health-connect-types.yml` (to be renamed `device-types.yml`) with `measurementType` entries.
- **Total calories** are sent as active plus resting energy per source, the same app on both sides, so the larger-wins choice compares like with like.
- **Sleep.** Samples are grouped per source into sessions with no gap over 30 minutes. A session's external id is the source plus its start minute, and its version a hash of its samples' UUIDs. When samples change, the phone regroups that night and sends its sessions, plus a deletion for any session id that no longer exists (the phone keeps the night's previous ids in `DeviceStore`).
- **Device names.** `sourceId` (bundle ID) is the app; `HKDevice.model` is the device. `sourceName` and `HKDevice.name` are the names people give their phones, so they're never read, sent or logged.
- **Deletions.** A deleted HealthKit sample comes back as a UUID only. For readings and workouts that UUID is the external id, so it's sent as a deletion. For daily totals and heart rate its day isn't known; every sync recounts today and yesterday, which covers nearly every edit. For sleep, the last 30 days are regrouped and any session sent before that's gone is deleted (`healthKit.sleep` in the device store keeps the ids and times, nothing else).
- **Resting burn.** Apple Health has no resting-burn reading, only resting energy in small samples. Each whole day's total is that day's reading (id `basal|<date>`); today waits until it's over.
- **Units.** Oxygen saturation and body fat arrive as fractions and are sent as percentages; distance in metres; energy in kcal.

### On the server: hubs

The API and tables are already neutral about where a record came from, except that the source is hard-coded as Health Connect. The changes:

- `POST /sync/{hub}` and `DELETE /sync/{hub}`, with `hub` = `health-connect` or `healthkit`. The old paths are the `health-connect` hub, so phones on older builds keep working. Same request body: `SyncBatchRequest` is already in ids, versions, origins and tokens.
- The status, type switches and ignored types take `?hub=HEALTH_CONNECT|APPLE_HEALTH` (default Health Connect; the status without one shows the hub synced most recently). The status says which hub it is, and each type's `record` is that hub's own name for it. Counts and sources still cover both hubs, as FR-DEV-12 asks.
- `ExternalRef.source` takes the hub, and so does `sleep_session.source`. `health_sync_state` gains a `hub` column (default `health_connect`), in its key.
- `EntrySource` gains `APPLE_HEALTH`, and every `== HEALTH_CONNECT` test (about eight: `EntryTables`, `OverrideService`, `LoggedEntries`, `BodyPhotoService`, `ChangeMeta`, `EntryService`) becomes `source.isDevice()`, so the engine treats both alike.
- **Daily totals across hubs** (FR-DEV-12). The day keeps its one device-day entry, so the engine and every screen are unchanged. Each hub's own totals are kept beside it in `device_day_hub` (sealed with the person's key), and the entry's figure for each metric is the larger of the hubs', with the hours of the hub whose steps won. Each hub's daily-total refs point at the same entry. A day synced before this has no `device_day_hub` row, so its figures are read back from its refs' versions. Disconnecting one hub with its data deleted works the shared days out again from the other hub alone; heart rate and hourly steps are per person, so they go only when no other hub is in use.
- Readings and sessions need nothing new: the 30-minute larger-wins and longer-session rules already compare by app, and a HealthKit app is just another app.

## 4. Background sync

- At launch, `AppDelegate` registers an `HKObserverQuery` and `enableBackgroundDelivery` (hourly) for each enabled type. Apple requires this at every launch, and the `com.apple.developer.healthkit.background-delivery` entitlement.
- When one fires, Swift starts a headless Flutter engine at the Dart entry point `healthKitBackgroundSync`, which shares its body with today's `healthSyncDispatcher` (open the device store, build the API client from the Keychain, run `HealthSync` for the types that changed). Swift calls the observer's completion handler when Dart finishes or at 25 seconds, whichever is first. A run that's cut short has sent whole batches only, and its anchors move only for what was sent.
- `workmanager` on iOS adds a periodic `BGAppRefreshTask` (identifier in `Info.plist`) running the same entry point, for types without fresh deliveries.
- A read while the phone is locked fails with "database inaccessible". That's normal: the run stops quietly and leaves the work for the next one.

## 5. The rest of the platform

| Area | Android today | iPhone |
|---|---|---|
| Secure screens (FR-PHOTO-09) | `FLAG_SECURE` through `app.relentless/secure_window` | Same channel. While "secure": a midnight cover on `willResignActive` (app switcher) and while `UIScreen.isCaptured` (recording, mirroring, sharing). Screenshots can't be blocked |
| Rest buzz (FR-TRN-10) | `VibrationEffect` waveform on `app.relentless/vibrate` | Same channel: a `CHHapticPattern` built from the same timings, foreground only. The locked-phone alert is a notification with `interruptionLevel: timeSensitive` (entitlement `com.apple.developer.usernotifications.time-sensitive`) |
| Reminders (§4.11) | `zonedSchedule`, re-set by `TimezoneChangedReceiver` | `flutter_local_notifications` on iOS. Repeating reminders use calendar triggers without a time zone, so iOS fires them at local time wherever the phone is. Checked on a phone in slice 4; if the plugin pins a zone, the app re-sets reminders on resume when the zone has changed. Unlogged-day prompts: a week ahead, under iOS's 64 |
| Photos | `image_picker`, then `image` strips EXIF | `image_picker` with `imageQuality` set so HEIC comes back as JPEG with its metadata; the date taken is read before stripping. Body photos' `pickMultiImage` gains the same setting. The camera is set to JPEG |
| Voice | `speech_to_text`, on-device | `speech_to_text` with `onDevice: true`; unavailable on-device means voice off, never server recognition |
| Tokens | `flutter_secure_storage` | Keychain with `first_unlock_this_device`. A `DeviceStore` flag marks the first launch after install, which clears leftover Keychain items |
| App lock | `local_auth`, fingerprint or face | `local_auth`, Face ID |
| Back | System back | `CupertinoPageTransitionsBuilder` for iOS in the theme, so pushed screens swipe back; the tour's pages already swipe |
| Insets | `showAppSheet`, `BottomActionBar`, `clearSystemBar` | Unchanged: they read `MediaQuery` padding, which includes the home indicator. The guard test covers both |

`Info.plist` texts, each saying why in one sentence: `NSHealthShareUsageDescription`, `NSCameraUsageDescription`, `NSMicrophoneUsageDescription`, `NSSpeechRecognitionUsageDescription`, `NSFaceIDUsageDescription`. No photo library text is needed (the picker), and no Health write text (the app only reads). `ITSAppUsesNonExemptEncryption` is false: only standard encryption.

## 6. CI, signing and TestFlight

A new workflow, `ios.yml`, on GitHub's hosted macOS runner (`macos-26`, pinned: the plugins need Xcode 26's iOS SDK). It never uses `CI_RUNS_ON` or a self-hosted runner.

- **Pull requests** (when `mobile/` changes): `flutter build ios --debug --no-codesign`. No secrets. `flutter analyze` and `flutter test` stay on Linux in the Mobile job, which already covers the Dart.
- **Merge to `main`:** `flutter build ipa` with the build number `github.run_number`, signed by Xcode's cloud-managed signing (`-allowProvisioningUpdates` with the App Store Connect API key), then uploaded to TestFlight by `xcodebuild -exportArchive` with `destination: upload`. No certificate or profile is stored anywhere. The key is written to a temp file and deleted in an `always()` step.
- **Secrets and variables:** `APP_STORE_CONNECT_KEY_P8` (secret); `APP_STORE_CONNECT_KEY_ID`, `APP_STORE_CONNECT_ISSUER_ID`, `APPLE_TEAM_ID`, `GOOGLE_OAUTH_IOS_CLIENT_ID` (variables). The server's Sign in with Apple key goes in Secret Manager, wired into Cloud Run by `deploy.yml`.
- **Time and cost:** about 15 to 20 minutes a build, free on a public repo.
- The build label (version, SHA, UTC time) is passed with `--dart-define` as on Android.

## 7. Slices (M10)

Each slice is a branch and a pull request to `main`, in this order. Android keeps working after every one.

1. **ios-shell**: `ios/` folder, bundle ID, icon and launch screen, `Info.plist` texts, Keychain options, iOS page transitions, the unsigned PR build in CI. The app runs on a simulator with Apple Health and Apple sign-in hidden.
2. **ios-sign-in**: `/auth/apple` and linking on the server, Sign-in methods in Settings, both buttons on iPhone.
3. **ios-health-server**: the hub on the server (paths, columns, `EntrySource.isDevice()`, totals across hubs, new registry keys). Android unaffected and tested as such.
4. **ios-health-app**: `HealthKitSyncSource`, the Swift anchored-query module, sleep grouping, the combined-total candidate, the connect and status screens' iPhone wording, background delivery.
5. **ios-platform**: secure screens, rest buzz and time-sensitive alert, reminders, photos (HEIC), voice.
6. **ios-release**: signing and TestFlight upload. Then `ios.preview` comes off.

Slices 2 and 3 can run in parallel; 4 needs 3. Anything that stands in for a later slice is tagged `INTEGRATION(M10): …` and listed in its pull request.

## 8. Risks

- **No iPhone to test on.** Apple Health, the camera, background delivery and Sign in with Apple need a real phone. Without one, M10 stops after slice 3.
- **Background sync is iOS's call.** Some days data will only come in when the app opens. The spec says so plainly rather than promising hourly.
- **Read permissions are invisible.** A type the user didn't allow looks like no data; the wording carries this, and quiet types learn from data, so nothing misfires.
- **App name.** "Relentless" may be taken on the App Store; the store name can differ from the home-screen name (for example "Relentless: AI Health Coach").
- **App Review** (later, R3): a health app that sends data to an AI is looked at closely. The consents and the in-app deletion are already in place; the review account needs made-up data.
