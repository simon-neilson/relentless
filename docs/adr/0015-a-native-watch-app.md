# ADR 0015: A native Wear OS watch app, with the phone as the hub

- Status: accepted (the owner asked for set logging as quick as the fastest gym loggers and a watch app for it, designed for Samsung's Galaxy Watch, and said yes to the design on 3 December 2026)
- Date: 3 December 2026
- Spec: §4.27 (FR-WATCH-01 to FR-WATCH-13), FR-TRN-08, FR-TRN-10, FR-TRN-14, FR-TRN-20, §8.4, §8.9, §13 (M22), D65
- Design: [design/DESIGN.md](../design/DESIGN.md), "The watch"

## Context

A set is logged dozens of times a session, between sets, often with the phone on a bench or in a locker. The phone's live session already fills in targets and logs a set in one tap, but the phone has to be at hand. The owner wears a Galaxy Watch, which runs Wear OS. Watch apps for gym logging are often blamed for lost sets and for not working without the phone nearby, so a watch app that does either is worse than none.

## Options for how it's built

1. **Flutter on the watch, sharing the app's Dart code.** The set-flow rules would be written once. But Flutter has no Wear OS support of its own: round screens, rotary input and ambient mode come from small community packages. The tile, the ongoing activity on the watch face and Health Services run as native Android services without the app's screens, so they'd be Kotlin anyway, and a Flutter engine is slow to start and costly on a watch's battery.
2. **Native Kotlin with Compose for Wear OS.** Material 3 for Wear gives the edge button, curved text, scaling lists and rotary scrolling as stock parts, and the tile, ongoing activity and Health Services are first-class. The cost is a small part of the set-flow rules written a second time, in Kotlin.
3. **No watch app: the phone's notification on the watch.** Galaxy Watches show a phone's notifications with their buttons, so a good session notification works from the wrist. It's cheap and worth doing anyway, but it can't adjust figures with the bezel, log a set with the phone away, or record heart rate per set.

## Options for the link

1. **The phone is the hub.** The watch talks only to the phone over Wear OS's Data Layer and holds no sign-in. Everything it does goes through the phone's live-session code and the phone's outbox to the server.
2. **The watch talks to the server.** It would work with the phone at home, but the watch would need its own sign-in and token refresh, its own copy of the API client, and the server would see two writers to one live session.

## Decisions

1. **Native Kotlin with Compose for Wear OS (option 2), and the phone's notification too (option 3).** The watch module is `mobile/android/wear`, Wear OS 3 and later. The notification is FR-TRN-10's, so the watch helps even before its app is installed.
2. **The phone is the hub.** Watch operations carry ids made on the watch, so sending one twice is harmless. The watch keeps each in its own store until the phone confirms it. The phone applies them through `LiveSessionController`, as its own taps, so the rules can't differ.
3. **One set of rules, two copies, one set of tests.** The few rules the watch needs with the phone away are checked by the same JSON cases in Dart and in Kotlin. These are moving on after a set, the rest cascade, targets carried forward and reps to beat last time. Everything else, such as targets and learned steps, comes from the phone ready-made.
4. **Same id, same key.** The Data Layer only connects apps with the same application id and signing key. The watch app is `app.relentless`, signed with the phone's release key in the Android APK workflow, and published beside the phone's APK.
5. **Sideloaded for now, Google Play later.** Play re-signs apps with its own key, so the phone app would have to come from Play too, and that's a separate decision.
6. **Heart rate only where it counts, and never added.** Heart rate is recorded only for sessions whose category or type burns energy. The watch's burn is one more device measure in FR-TRN-14's larger of, never a sum. The watch never ends another app's workout.

## Consequences

- A second UI toolkit and language in the repo, and a second app to install on the watch. CI builds and tests the module on Linux, with screenshot tests and no emulator.
- A watch a version behind the phone must still work, so the protocol is versioned JSON.
- The first test on a real watch is the owner's. Nothing here can run a watch.
