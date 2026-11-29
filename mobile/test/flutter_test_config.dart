import 'dart:async';

import 'package:flutter_test/flutter_test.dart';

import 'helpers/fonts.dart';
import 'helpers/tolerant_golden_comparator.dart';

/// Runs around every test file.
Future<void> testExecutable(FutureOr<void> Function() testMain) async {
  TestWidgetsFlutterBinding.ensureInitialized();

  // Real fonts instead of the test font's boxes, so goldens look like the app.
  await loadAppFonts();

  if (goldenFileComparator case final LocalFileComparator local) {
    goldenFileComparator = TolerantGoldenComparator(
      local.basedir.resolve('test.dart'),
    );
  }

  await testMain();
}
