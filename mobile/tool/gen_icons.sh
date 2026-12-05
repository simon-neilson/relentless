#!/usr/bin/env bash
# Regenerates the app icon: the vector sources, then every PNG made from them.
#
#   tool/gen_icons.sh
#
# 1. tool/generate_icons.dart writes the SVGs in docs/design/icon/ and the vector drawables in
#    android/app/src/main/res/drawable/ (the adaptive icon's layers, the system splash icon and
#    the notification icon).
# 2. Headless Chrome renders the SVGs to PNG:
#      android/app/src/main/res/mipmap-*/ic_launcher.png   legacy launcher icon, 48 dp
#      ../docs/design/icon/play_store_512.png              Play Store listing icon
#      ios/Runner/Assets.xcassets/AppIcon.appiconset/      iPhone icon, 1024 px, no alpha
#      ios/Runner/Assets.xcassets/LaunchImage.imageset/    iPhone launch screen's ring and mark
#      ../docs/design/icon/preview.png                     the check sheet, from preview.html
#
# Needs Chrome or Chromium. Set CHROME to its path if it isn't found. The PNGs are checked in,
# so CI doesn't run this.
set -euo pipefail

cd "$(dirname "$0")/.."

icons="$(cd ../docs/design/icon && pwd)"
res=android/app/src/main/res

find_chrome() {
  if [ -n "${CHROME:-}" ]; then
    echo "$CHROME"
    return
  fi
  local candidate
  for candidate in \
    "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" \
    "/Applications/Chromium.app/Contents/MacOS/Chromium" \
    google-chrome google-chrome-stable chromium chromium-browser; do
    if command -v "$candidate" >/dev/null 2>&1; then
      echo "$candidate"
      return
    fi
  done
  echo "gen_icons.sh: Chrome or Chromium not found. Set CHROME to its path." >&2
  exit 1
}

chrome="$(find_chrome)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

# screenshot <page url> <width> <height> <png>: a transparent page, one pixel per CSS pixel.
screenshot() {
  mkdir -p "$(dirname "$4")"
  "$chrome" --headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=1 \
    --default-background-color=00000000 --user-data-dir="$work/profile" \
    --window-size="$2,$3" --screenshot="$4" "$1" >/dev/null 2>&1
  if [ ! -s "$4" ]; then
    echo "gen_icons.sh: Chrome didn't write $4" >&2
    exit 1
  fi
  echo "  $4"
}

# render <svg name> <pixels> <png>: one SVG, scaled to a square PNG.
render() {
  cat >"$work/page.html" <<HTML
<!doctype html>
<html><body style="margin:0;background:transparent">
<img src="file://$icons/$1.svg" width="$2" height="$2" style="display:block">
</body></html>
HTML
  screenshot "file://$work/page.html" "$2" "$2" "$3"
}

dart run tool/generate_icons.dart

echo "Rendering PNGs:"
# The legacy launcher icon is 48 dp, at each density's pixels per dp.
render icon_legacy 48 "$res/mipmap-mdpi/ic_launcher.png"
render icon_legacy 72 "$res/mipmap-hdpi/ic_launcher.png"
render icon_legacy 96 "$res/mipmap-xhdpi/ic_launcher.png"
render icon_legacy 144 "$res/mipmap-xxhdpi/ic_launcher.png"
render icon_legacy 192 "$res/mipmap-xxxhdpi/ic_launcher.png"

render icon 512 "$icons/play_store_512.png"

# iPhone (FR-IOS-08). One 1024 px icon, which Xcode scales for every size. iOS masks it
# itself, and the App Store refuses an alpha channel, so it's flattened onto bg.base.
ios=ios/Runner/Assets.xcassets
render icon 1024 "$work/ios_icon.png"
dart run tool/flatten_png.dart "$work/ios_icon.png" "$ios/AppIcon.appiconset/Icon-1024.png"
# The launch screen's ring and mark: the system splash's, at 1x, 2x and 3x of its 288 pt,
# centred on bg.base, so the Flutter splash takes over without anything moving.
render icon_splash 288 "$ios/LaunchImage.imageset/LaunchImage.png"
render icon_splash 576 "$ios/LaunchImage.imageset/LaunchImage@2x.png"
render icon_splash 864 "$ios/LaunchImage.imageset/LaunchImage@3x.png"

screenshot "file://$icons/preview.html" 1000 760 "$icons/preview.png"
