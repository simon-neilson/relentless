import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/settings/structure/settings_places.dart';

/// Guards on settings being held as data (FR-SET-08 to FR-SET-10): a short
/// top level, a place for every screen under Profile, and every anchor on a
/// screen.
void main() {
  /// Every anchor written on a screen in the app's code: a `SettingAnchor`'s
  /// id, or a category page row's anchor.
  Set<String> anchorsOnScreens() => {
    for (final file in Directory('lib').listSync(recursive: true))
      if (file is File && file.path.endsWith('.dart'))
        for (final match in RegExp(
          r"""(?:SettingAnchor\(\s*id|anchor):\s*'([^']+)'""",
        ).allMatches(file.readAsStringSync()))
          match[1]!,
  };

  test('the top level has at most eight categories, each once', () {
    expect(settingsCategories.length, lessThanOrEqualTo(8));
    expect({
      for (final c in settingsCategories) c.id,
    }, hasLength(settingsCategories.length));
  });

  test('each place has its own anchor, and that anchor is on its screen', () {
    final anchors = [for (final p in settingPlaces) p.anchor];
    expect(anchors.toSet(), hasLength(anchors.length));
    final onScreens = anchorsOnScreens();
    for (final anchor in anchors) {
      expect(onScreens, contains(anchor), reason: anchor);
    }
  });

  test('every server setting with a control on the phone has a place', () {
    final defaults = File('../backend/src/main/resources/settings/defaults.yml')
        .readAsStringSync();
    final homes = [
      for (final match in RegExp(
        r'^\s+home:\s*"?([A-Za-z.]+)"?\s*$',
        multiLine: true,
      ).allMatches(defaults))
        match[1]!,
    ];
    expect(homes, isNotEmpty);
    for (final home in homes) {
      expect(placeAt(home), isNotNull, reason: home);
    }
  });

  test('every screen under Profile and Settings can be found', () {
    final routes = File('lib/routing/app_routes.dart').readAsStringSync();
    final names = [
      for (final match in RegExp(
        r"static const (\w+) =\s*'(?:/profile/|/settings/|\$(?:profile|dataPrivacy|yourCoach|sources|calendarFeeds)/)",
      ).allMatches(routes))
        match[1]!,
    ];
    // Reached from within a screen that has its place, or Search itself.
    const within = {'settingsSearch', 'coachUploadNew', 'calendarFeedAdd'};
    final linked = [
      File('lib/features/settings/structure/settings_places.dart'),
      File('lib/features/settings/structure/category_screen.dart'),
    ].map((f) => f.readAsStringSync()).join();
    expect(names, isNotEmpty);
    for (final name in names) {
      if (within.contains(name)) continue;
      expect(linked, contains('AppRoutes.$name'), reason: name);
    }
  });
}
