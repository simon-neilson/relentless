#!/usr/bin/env bash
#
# Builds the release APK for the owner's phone from the current checkout, and the watch app's beside
# it (SPEC §8.9), and with --publish uploads both to the rolling GitHub pre-release the phone
# downloads from (docs/SETUP.md §4).
# GitHub Actions runs it on every merge to main that changes the app
# (.github/workflows/android-apk.yml); it works the same on a Mac.
#
#   tool/build_phone_apk.sh              build, then print the APK's path and size
#   tool/build_phone_apk.sh --publish    build, then replace relentless.apk, relentless-watch.apk
#                                        and relentless-version.json on `latest-android`
#   tool/build_phone_apk.sh --no-minify  build without R8, to rule it out if a release build
#                                        misbehaves and a debug build doesn't
#
# The build:
#   - talks to the deployed API. Set API_BASE_URL to use another one (HTTPS only: release builds
#     refuse plain HTTP).
#   - signs in with Google using the OAuth web client ID in GOOGLE_SERVER_CLIENT_ID (the Android APK
#     workflow sets it from the GOOGLE_OAUTH_WEB_CLIENT_ID repo variable). Without it, the app says
#     Google sign-in isn't set up, and only the password sign-in for older accounts works.
#   - gets a new versionCode every time: minutes since 1970 (UTC), so a later build always
#     installs over an earlier one. Set BUILD_NUMBER to choose it yourself.
#   - is for 64-bit ARM, which every current Galaxy phone is. That keeps the APK small.
#   - builds the watch app (mobile/android/wear) with the same versionCode and key: the watch only
#     talks to a phone app signed with the same key.
#   - is signed with the release key when RELENTLESS_KEYSTORE_PATH and
#     RELENTLESS_KEYSTORE_PASSWORD are set (the Android APK workflow sets them from GitHub
#     secrets), and otherwise with the debug key of the machine that builds it. Android only
#     updates an app from the same key, so --publish refuses to run without the release key.
#
# Needs Flutter and the Android SDK; --publish also needs the GitHub CLI, signed in, and keytool.

set -euo pipefail

readonly RELEASE_TAG="latest-android"
readonly ASSET_NAME="relentless.apk"
readonly WATCH_ASSET_NAME="relentless-watch.apk"
readonly VERSION_ASSET_NAME="relentless-version.json"
readonly DEFAULT_API_BASE_URL="https://relentless-api-t6hxkpnk5a-ts.a.run.app"
readonly NOTES_COMMITS=15

publish=false
minify=true
for arg in "$@"; do
  case "$arg" in
    --publish) publish=true ;;
    --no-minify) minify=false ;;
    -h | --help)
      sed -n '3,27p' "$0" | sed 's/^# \{0,1\}//'
      exit 0
      ;;
    *)
      echo "Unknown option: $arg (try --help)" >&2
      exit 2
      ;;
  esac
done

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root/mobile"

api_base_url="${API_BASE_URL:-$DEFAULT_API_BASE_URL}"
if [[ "$api_base_url" != https://* ]]; then
  echo "API_BASE_URL must start with https:// (release builds refuse plain HTTP)." >&2
  exit 2
fi

build_number="${BUILD_NUMBER:-$(($(date -u +%s) / 60))}"
if ! [[ "$build_number" =~ ^[0-9]+$ ]] || ((build_number < 1 || build_number > 2100000000)); then
  echo "BUILD_NUMBER must be a whole number from 1 to 2100000000." >&2
  exit 2
fi

commit="$(git rev-parse --short HEAD)"
branch="$(git rev-parse --abbrev-ref HEAD)"
dirty=""
if [[ -n "$(git status --porcelain)" ]]; then
  dirty=" plus uncommitted changes"
fi

release_key=false
if [[ -n "${RELENTLESS_KEYSTORE_PATH:-}" ]]; then
  [[ -f "$RELENTLESS_KEYSTORE_PATH" ]] || { echo "RELENTLESS_KEYSTORE_PATH isn't a file." >&2; exit 2; }
  [[ -n "${RELENTLESS_KEYSTORE_PASSWORD:-}" ]] || { echo "Set RELENTLESS_KEYSTORE_PASSWORD too." >&2; exit 2; }
  release_key=true
fi

if $publish; then
  # Fail before the build, not after it.
  command -v gh >/dev/null || { echo "--publish needs the GitHub CLI (gh)." >&2; exit 1; }
  gh auth status >/dev/null 2>&1 || { echo "--publish needs gh signed in: gh auth login" >&2; exit 1; }
  # A build signed with any other key won't install over the phone's copy.
  $release_key || { echo "--publish needs the release key: set RELENTLESS_KEYSTORE_PATH and RELENTLESS_KEYSTORE_PASSWORD." >&2; exit 1; }
fi

echo "Building $commit$dirty ($branch), versionCode $build_number, API $api_base_url"
if $release_key; then
  echo "Signing with the release key."
else
  echo "Signing with this machine's debug key: it won't install over a published build."
fi

if ! $minify; then
  echo "R8 is off for this build (--no-minify)."
  # Read by Flutter's Gradle plugin as the project property `shrink`.
  export ORG_GRADLE_PROJECT_shrink=false
fi

# TEMPORARY: a tiny label on every screen with the version, commit and build time, so a
# screenshot says which build it's from (mobile/README.md, "Build label"). Set
# SHOW_BUILD_LABEL=false to build without it.
version_name="$(sed -n 's/^version: *\([^+ ]*\).*/\1/p' pubspec.yaml)"
build_label_commit="$commit"
[[ -z "$dirty" ]] || build_label_commit="$commit+dirty"

if [[ -z "${GOOGLE_SERVER_CLIENT_ID:-}" ]]; then
  echo "GOOGLE_SERVER_CLIENT_ID isn't set, so this build can't sign in with Google." >&2
fi

# TEMPORARY: Testing tools in Data & privacy, to save and load a profile data set (backend/README.md,
# "Profile data set"). Set TESTING_TOOLS=false to build without them.

flutter build apk --release \
  --target-platform android-arm64 \
  --build-number "$build_number" \
  --dart-define "API_BASE_URL=$api_base_url" \
  --dart-define "GOOGLE_SERVER_CLIENT_ID=${GOOGLE_SERVER_CLIENT_ID:-}" \
  --dart-define "SHOW_BUILD_LABEL=${SHOW_BUILD_LABEL:-true}" \
  --dart-define "TESTING_TOOLS=${TESTING_TOOLS:-true}" \
  --dart-define "BUILD_VERSION=$version_name+$build_number" \
  --dart-define "BUILD_COMMIT=$build_label_commit" \
  --dart-define "BUILD_TIME=$(date -u '+%Y-%m-%d %H:%MZ')"

built="build/app/outputs/flutter-apk/app-release.apk"
[[ -f "$built" ]] || { echo "The build finished but $built isn't there." >&2; exit 1; }

# Under the name the release asset has, so the upload needs no renaming.
out_dir="$repo_root/mobile/build/phone"
mkdir -p "$out_dir"
apk="$out_dir/$ASSET_NAME"
cp "$built" "$apk"

# The watch app, with the phone's versionCode and key (SPEC §8.9).
echo
echo "Building the watch app"
(
  cd android/wear
  ./gradlew --no-daemon assembleRelease \
    -PversionCode="$build_number" -PversionName="$version_name"
)
watch_built="android/wear/build/outputs/apk/release/relentless-watch-release.apk"
[[ -f "$watch_built" ]] || { echo "The watch build finished but $watch_built isn't there." >&2; exit 1; }
# The phone finds the watch app by its capability list (WatchLink.kt), which resource shrinking
# drops without its keep rule (wear/src/main/res/raw/keep.xml).
unzip -p "$watch_built" resources.arsc | grep -ac android_wear_capabilities >/dev/null ||
  { echo "The watch build has lost its capability list, so the phone can't find it." >&2; exit 1; }
watch_apk="$out_dir/$WATCH_ASSET_NAME"
cp "$watch_built" "$watch_apk"

# Which builds these are, for the server's update check (SPEC FR-UPD-02): it nudges older phones
# and watches to update, so it's published with them, never ahead of them.
version_json="$out_dir/$VERSION_ASSET_NAME"
cat >"$version_json" <<JSON
{
  "android": {"versionCode": $build_number, "versionName": "$version_name", "commit": "$commit", "builtAt": "$(date -u '+%Y-%m-%dT%H:%M:%SZ')"},
  "wear": {"versionCode": $build_number, "versionName": "$version_name", "commit": "$commit", "builtAt": "$(date -u '+%Y-%m-%dT%H:%M:%SZ')"}
}
JSON

bytes="$(wc -c <"$apk" | tr -d ' ')"
size="$(awk -v b="$bytes" 'BEGIN { printf "%.1f MB", b / 1048576 }')"
watch_size="$(awk -v b="$(wc -c <"$watch_apk" | tr -d ' ')" 'BEGIN { printf "%.1f MB", b / 1048576 }')"
echo
echo "APK:   $apk"
echo "Size:  $size ($bytes bytes)"
echo "Watch: $watch_apk ($watch_size)"

if ! $publish; then
  exit 0
fi

built_at="$(date -u '+%Y-%m-%d %H:%M UTC')"
title="Relentless for Android: $commit ($built_at)"
notes="$(mktemp)"
trap 'rm -f "$notes"' EXIT
{
  echo "Built from \`$commit\`$dirty on \`$branch\`, $built_at. versionCode $build_number, $size."
  if ! $minify; then
    echo "Built without R8 (--no-minify)."
  fi
  echo
  echo "To install: download **$ASSET_NAME** below on the phone and open it (docs/SETUP.md §4)."
  echo "It's signed with the release key, so it installs over the previous build."
  echo "**$WATCH_ASSET_NAME** ($watch_size) is the watch app, installed on the watch itself."
  echo
  # The key's fingerprint, to check against the one in your password manager.
  fingerprint="$(keytool -list -v -keystore "$RELENTLESS_KEYSTORE_PATH" \
    -storepass:env RELENTLESS_KEYSTORE_PASSWORD -alias "${RELENTLESS_KEY_ALIAS:-relentless}" \
    | sed -n 's/^[[:space:]]*SHA256: //p' | head -1)"
  echo "Signing certificate SHA-256: \`$fingerprint\`"
  echo
  echo "Latest changes:"
  echo
  git log "-$NOTES_COMMITS" --pretty='- %h %s'
  echo
  echo "The \`$RELEASE_TAG\` tag only anchors this rolling pre-release. The commit above is what was built."
} >"$notes"

echo
if gh release view "$RELEASE_TAG" >/dev/null 2>&1; then
  echo "Replacing $ASSET_NAME on the $RELEASE_TAG pre-release"
  gh release upload "$RELEASE_TAG" "$apk" "$watch_apk" --clobber
  # Last, so the update check never points at a build that isn't there yet.
  gh release upload "$RELEASE_TAG" "$version_json" --clobber
  gh release edit "$RELEASE_TAG" --title "$title" --notes-file "$notes" --prerelease
else
  echo "Creating the $RELEASE_TAG pre-release"
  gh release create "$RELEASE_TAG" "$apk" "$watch_apk" "$version_json" --title "$title" --notes-file "$notes" --prerelease
fi

echo "Published: $(gh release view "$RELEASE_TAG" --json url --jq .url)"
