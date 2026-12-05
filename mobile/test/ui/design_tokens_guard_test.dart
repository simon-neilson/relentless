import 'dart:io';

import 'package:flutter_test/flutter_test.dart';

/// Guards DESIGN.md: colours come from the Midnight Glass tokens
/// (`lib/theme/tokens.g.dart`, generated from docs/design/tokens.json), so a
/// screen can't drift from the design system with a colour typed by hand.
void main() {
  // Another company's logo keeps that company's own colours.
  const brandMarks = {'lib/features/auth/provider_button.dart'};

  test('no screen types a colour by hand', () {
    final literal = RegExp(r'Color\(0x[0-9A-Fa-f]{8}\)|Color\.fromARGB\(');
    final offenders = [
      for (final file in Directory('lib').listSync(recursive: true))
        if (file is File &&
            file.path.endsWith('.dart') &&
            !file.path.endsWith('.g.dart') &&
            !file.path.contains('/theme/') &&
            !brandMarks.contains(file.path.replaceAll(r'\', '/')) &&
            literal.hasMatch(file.readAsStringSync()))
          file.path,
    ];
    expect(
      offenders,
      isEmpty,
      reason:
          'Use TokenColors, or add a token to docs/design/tokens.json and '
          'run dart run tool/generate_design_tokens.dart.',
    );
  });
}
