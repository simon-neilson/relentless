# Phone checklist

What only a real phone can check (TEST-STRATEGY §5.4): the platform services that the tests replace with fakes. When a pull request changes one of these areas, run its section on the APK from the `latest-android` pre-release after the merge, and note in the pull request or its thread that you did. That's the "checked on the phone" step in the definition of done (SPEC §11.5).

Each step names what you do and what you should see. Use a test account, never real health figures in a screenshot that leaves the phone.

## Every build

- [ ] The build label in the bottom-right corner shows the commit you expect.
- [ ] No "Simulated AI" strip at the top. It shows only when the API simulates Claude, which production never does.
- [ ] Nothing at the bottom of a screen or sheet sits under the navigation bar, with both gesture and three-button navigation (Android Settings > Display > Navigation mode).

## Sign-in and lock

Changes to `features/auth`, `features/lock`, `features/startup`.

- [ ] Sign out, then sign in with Google: the account chooser appears, and you land on Today.
- [ ] Close the app fully and reopen it: still signed in, no chooser.
- [ ] With the app lock on, leave the app for longer than the lock time and come back: the lock screen asks for a fingerprint or face, and the device PIN works as a fallback.
- [ ] Turn the lock off in Settings: coming back no longer asks.

## Health Connect

Changes to `features/health_connect`, `core/sync`, `/api/v1/sync/**`.

- [ ] In Settings, connect Health Connect: Android's permission sheet lists the types the app asks for, and granting them shows each type's status.
- [ ] Walk a few hundred steps, then pull to refresh on Today: the steps and active burn move within a minute, and match Health Connect's own figure, or the larger source's figure where several report it.
- [ ] Turn one type off in the app's sync settings: its figure stops updating, and turning it back on brings it back.
- [ ] Revoke a permission in Health Connect itself: the app says that type is no longer shared, rather than showing zero.
- [ ] Leave the phone overnight: next morning, sleep and the previous day's totals are there without opening the app first.

## Time in apps you name

Changes to `features/settings/sources`.

- [ ] Add a source of this kind: Android's usage-access screen opens, and after you allow it the source shows today's minutes.
- [ ] Withdraw usage access in Android settings: the source says it can't read, rather than showing zero.

## Camera and photos

Changes to `features/body_photos`, `features/log/photos.dart`.

- [ ] Take a body photo: the pose guide shows over the camera, and the photo appears in the list after the analysis finishes.
- [ ] Try a screenshot on a body photo screen: Android blocks it, and the app switcher shows a blank card.
- [ ] Compare two body photos: both load, side by side, at the same scale.
- [ ] Log food from a photo: the camera opens, and the draft that comes back names the food.

## Voice

Changes to `features/log/speech.dart`, `features/log/voice_session.dart`.

- [ ] Hold to speak in Log and say a short meal: the words appear as you speak, and a pause sends them when voice auto-send is on.
- [ ] Deny the microphone permission, then try again: the app explains and offers Android's settings, rather than failing silently.

## Notifications and reminders

Changes to `features/reminders`, `features/train/set_timer_notice.dart`.

- [ ] Set a reminder two minutes ahead: the notification arrives on time with the phone locked, and tapping it opens the right screen.
- [ ] Turn notifications off for the app in Android settings: the reminders screen says so.
- [ ] In a live session, start a rest timer and lock the phone: the timer notification counts down, and it ends when the rest does.

## Offline

Changes to `api/`, `features/log/log_queue.dart`, `core/view_cache.dart`.

- [ ] Turn on aeroplane mode and log a reading: it's kept, and the app says it will send it.
- [ ] Turn aeroplane mode off: the reading sends once, with no duplicate, and Today updates.
