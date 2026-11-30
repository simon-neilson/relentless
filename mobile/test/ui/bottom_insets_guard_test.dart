import 'dart:io';

import 'package:flutter_test/flutter_test.dart';

/// Guards DESIGN.md §3, "Bottom insets": every bottom-anchored action goes
/// through `lib/ui/bottom_insets.dart`, so none can slip under the phone's
/// navigation bar again.
void main() {
  const primitives = 'lib/ui/bottom_insets.dart';
  final sources = Directory('lib')
      .listSync(recursive: true)
      .whereType<File>()
      .where((f) => f.path.endsWith('.dart') && !f.path.endsWith('.g.dart'))
      .where(
        (f) => !f.path.contains('/generated/') && !f.path.contains('/l10n/'),
      )
      .map(
        (f) => (path: f.path.replaceAll(r'\', '/'), text: f.readAsStringSync()),
      )
      .toList();

  List<String> offenders(bool Function(String text) breaks) => [
    for (final source in sources)
      if (source.path != primitives && breaks(source.text)) source.path,
  ];

  test('sheets open with showAppSheet, not showModalBottomSheet', () {
    expect(
      offenders((text) => text.contains('showModalBottomSheet')),
      isEmpty,
      reason:
          'showAppSheet keeps the sheet clear of the navigation bar and '
          'the keyboard (lib/ui/bottom_insets.dart).',
    );
  });

  test('nothing adds the bottom insets by hand', () {
    final byHand = RegExp(
      r'MediaQuery\.(paddingOf|viewPaddingOf|viewInsetsOf)\(|'
      r'MediaQuery\.of\([^)]*\)\.(padding|viewPadding|viewInsets)\b',
    );
    expect(
      offenders(byHand.hasMatch),
      isEmpty,
      reason:
          'Use clearSystemBar, BottomActionBar, showAppSheet or '
          'systemBarInset (lib/ui/bottom_insets.dart).',
    );
  });

  test('every full screen keeps its content clear of the navigation bar', () {
    // A screen drawn on the app's background is a full screen, unless it is
    // the shell, whose bottom bar does this for the tabs.
    final clears = RegExp(
      r'clearSystemBar|BottomActionBar|SafeArea\(|FormPage\(',
    );
    expect(
      offenders(
        (text) =>
            text.contains('ScreenBackground(') &&
            !text.contains('class ScreenBackground') &&
            !text.contains('bottomNavigationBar:') &&
            !clears.hasMatch(text),
      ),
      isEmpty,
      reason:
          'Give the scroll view clearSystemBar padding, or pin actions '
          'in a BottomActionBar.',
    );
  });
}
