# Relentless app

The Flutter app for Relentless (see [the spec](../docs/SPEC.md), §8.2). Android only for now, built on the stable channel.

## What's here (M2)

| Folder | What it holds | Spec |
|---|---|---|
| `lib/theme/` | The Midnight Glass theme. `tokens.g.dart` is generated from [`docs/design/tokens.json`](../docs/design/tokens.json) | §7.1, D18 |
| `lib/ui/` | Design-system widgets: `GlassCard`, `GradientText`, `BrandRing`, `BrandMark`, `Wordmark`, `BottomNav`, `SectionLabel` | [DESIGN.md](../docs/design/DESIGN.md) §6 |
| `lib/features/startup/` | The animated splash, and the start-up work it hides | NFR-UX-07 |
| `lib/features/shell/` | The five tabs and the bottom bar. The tabs are placeholders until their milestones | §7.3 |
| `lib/features/profile/` | Profile, opened from the avatar | §7.3 |
| `lib/routing/` | Routes ([go_router](https://pub.dev/packages/go_router)) | §8.2 |
| `lib/l10n/` | All the app's copy, in `app_en.arb` | FR-ACC-08 |

State is managed with [Riverpod](https://riverpod.dev), without code generation. Icons are [Lucide](https://lucide.dev): 24 px outlines with a 2 px stroke, as DESIGN.md §7 asks.

## Run it

You need Flutter 3.50 (stable) and the Android SDK. Plug in the phone with USB debugging on ([SETUP.md](../docs/SETUP.md) §4), then:

```bash
flutter run
```

## Tests and checks

```bash
flutter analyze
```

```bash
flutter test
```

CI runs these, checks formatting and generated code, and builds a debug APK (`.github/workflows/ci.yml`, job `mobile`).

- **Widget tests** sit next to what they test, under `test/`.
- **Golden tests** in `test/goldens/` render whole screens with the real fonts, as a phone would. They're rendered and checked on Linux, as in CI; other platforms anti-alias text slightly differently, so a Mac skips them. When you change how a screen looks on purpose, CI's golden tests fail and the run keeps a `goldens` artifact with the diffs and a fresh set of images. Check the diffs, then copy the new images into `test/goldens/images/` and commit them:

  ```bash
  gh run download <run-id> --name goldens --dir /tmp/goldens
  ```

  ```bash
  cp /tmp/goldens/goldens/images/*.png test/goldens/images/
  ```

## Generated code

Both are checked in, and CI fails if they're out of date.

- **Design tokens.** After changing `docs/design/tokens.json`:

  ```bash
  dart run tool/generate_design_tokens.dart
  ```

  This writes `lib/theme/tokens.g.dart` and the Android colours in `android/app/src/main/res/values/tokens_colors.xml`, which the launcher icon and system splash use.

- **Strings.** After changing `lib/l10n/app_en.arb`, run `flutter gen-l10n` (or any `flutter` command that builds).

## Fonts

Space Grotesk and Inter are bundled in `assets/fonts/` from [Google Fonts](https://github.com/google/fonts), under the SIL Open Font License (`OFL-*.txt`). They're variable fonts, so one file each covers every weight. Bundling them means the app fetches nothing at run time.
