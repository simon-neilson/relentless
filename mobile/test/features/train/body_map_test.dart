import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/train/body_map.dart';
import 'package:relentless/features/train/body_map_paths.g.dart';
import 'package:relentless/features/train/report_widgets.dart';
import 'package:relentless/l10n/app_localizations.dart';
import 'package:relentless/theme/app_theme.dart';
import 'package:relentless/theme/tokens.g.dart';
import 'package:relentless/ui/screen_background.dart';

import '../../helpers/goldens.dart';

/// The system's muscle keys (the training library's seed data). A user's own
/// muscles have keys the figure doesn't draw, and simply aren't shown.
const _systemMuscles = [
  'upper_chest', 'mid_chest', 'lower_chest', //
  'lats', 'mid_back', 'upper_traps', 'lower_back',
  'front_delts', 'side_delts', 'rear_delts',
  'biceps', 'triceps', 'forearms',
  'quads', 'hamstrings', 'glutes', 'calves', 'adductors', 'abductors',
  'abs', 'obliques',
];

Widget _app(Widget child) => MaterialApp(
  debugShowCheckedModeBanner: false,
  theme: AppTheme.dark(),
  localizationsDelegates: AppLocalizations.localizationsDelegates,
  supportedLocales: AppLocalizations.supportedLocales,
  home: Scaffold(
    body: ScreenBackground(
      child: Padding(
        padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
        child: Align(alignment: Alignment.topCenter, child: child),
      ),
    ),
  ),
);

void main() {
  test('the app draws the same figure as the web', () {
    final web = jsonDecode(
      File('../web/src/features/train/body-map.json').readAsStringSync(),
    ) as Map<String, dynamic>;
    expect(web['outline'], bodyMapOutline);
    for (final (name, view) in [
      ('front', bodyMapFront),
      ('back', bodyMapBack),
    ]) {
      final side = web[name] as Map<String, dynamic>;
      expect(
        (side['muscles'] as Map).map(
          (k, v) => MapEntry(k, (v as List).cast<String>()),
        ),
        view.muscles,
      );
      expect((side['neutral'] as List).cast<String>(), view.neutral);
    }
  });

  test('every system muscle is drawn, on both sides of the body', () {
    for (final key in _systemMuscles) {
      final paths = [
        ...?bodyMapFront.muscles[key],
        ...?bodyMapBack.muscles[key],
      ];
      expect(paths, isNotEmpty, reason: key);
      // Mirrored, so always in left and right pairs.
      expect(paths.length.isEven, isTrue, reason: key);
    }
  });

  test('every path parses to a closed shape inside the canvas', () {
    const canvas = Rect.fromLTWH(0, 0, bodyMapWidth, bodyMapHeight);
    for (final d in [
      bodyMapOutline,
      for (final view in [bodyMapFront, bodyMapBack]) ...[
        ...view.neutral,
        ...view.muscles.values.expand((p) => p),
      ],
    ]) {
      final bounds = bodyMapPath(d).getBounds();
      expect(canvas.contains(bounds.topLeft), isTrue, reason: d);
      expect(canvas.contains(bounds.bottomRight), isTrue, reason: d);
    }
  });

  testWidgets('body map, a push and pull week', skip: skipGoldens, (
    tester,
  ) async {
    tester.view
      ..physicalSize = const Size(393 * 2, 452 * 2)
      ..devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    // Made-up shares of the busiest muscle's weekly volume.
    await tester.pumpWidget(
      _app(
        const ReportCard(
          label: 'Body map',
          hero: true,
          children: [
            BodyMap(
              semanticsLabel: 'Body map',
              intensity: {
                'mid_chest': 1,
                'upper_chest': 0.8,
                'lower_chest': 0.55,
                'lats': 0.85,
                'mid_back': 0.6,
                'front_delts': 0.6,
                'rear_delts': 0.35,
                'side_delts': 0.3,
                'triceps': 0.7,
                'biceps': 0.4,
                'quads': 0.45,
                'glutes': 0.4,
                'hamstrings': 0.25,
                'calves': 0.1,
                'abs': 0.2,
              },
            ),
          ],
        ),
      ),
    );
    await tester.pumpAndSettle();
    await expectLater(
      find.byType(MaterialApp),
      matchesGoldenFile('../../goldens/images/body_map.png'),
    );
  });
}
