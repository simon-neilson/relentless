import 'dart:async';

import 'package:flutter_test/flutter_test.dart';

import 'helpers/fonts.dart';

/// Runs around every test file.
Future<void> testExecutable(FutureOr<void> Function() testMain) async {
  TestWidgetsFlutterBinding.ensureInitialized();

  // Real fonts instead of the test font's boxes, so goldens look like the app.
  await loadAppFonts();

  await testMain();
}
