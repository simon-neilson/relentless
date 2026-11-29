import 'package:flutter/services.dart';

/// Loads the app's bundled fonts and the Lucide icon font for tests. Without
/// this, widget tests draw every glyph as a box.
Future<void> loadAppFonts() async {
  const fonts = {
    'Space Grotesk': 'assets/fonts/SpaceGrotesk.ttf',
    'Inter': 'assets/fonts/Inter.ttf',
    'packages/lucide_icons_flutter/Lucide':
        'packages/lucide_icons_flutter/assets/lucide.ttf',
  };
  for (final MapEntry(key: family, value: asset) in fonts.entries) {
    await (FontLoader(family)..addFont(rootBundle.load(asset))).load();
  }
}
