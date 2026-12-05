import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/log/photos.dart';
import 'package:relentless/features/log/processed_card.dart';
import 'package:relentless/features/log/speech.dart';
import 'package:relentless/routing/app_routes.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_log_backend.dart';
import '../../helpers/fake_photos.dart';
import '../../helpers/fake_speech.dart';

/// 10 am on Sunday 29 November 2026, the day the tests log to.
DateTime testNow() => DateTime(2026, 11, 29, 10);

/// Starts the app signed in, with the Log fakes, on the Today tab.
/// [prepare] sets the fakes up before the app asks for anything.
/// The speech recogniser is [speech], or a fake that hears nothing.
Future<FakeLogBackend> startApp(
  WidgetTester tester, {
  void Function(FakeLogBackend log)? prepare,
  FakeSpeechRecogniser? speech,
  FakePhotoPicker? photos,
  List<Override> overrides = const [],
  bool universalInput = false,
}) async {
  tester.usePhoneScreen();
  final backend = FakeBackend();
  final log = FakeLogBackend(backend);
  prepare?.call(log);
  await tester.pumpApp(
    backend: backend,
    universalInput: universalInput,
    overrides: [
      clockProvider.overrideWithValue(testNow),
      speechRecogniserProvider.overrideWithValue(
        speech ?? FakeSpeechRecogniser(),
      ),
      photoPickerProvider.overrideWithValue(photos ?? FakePhotoPicker()),
      ...overrides,
    ],
  );
  await tester.skipSplash();
  return log;
}

/// Starts the app as [startApp] does, and opens the Log tab.
Future<FakeLogBackend> openLog(
  WidgetTester tester, {
  void Function(FakeLogBackend log)? prepare,
  FakeSpeechRecogniser? speech,
  FakePhotoPicker? photos,
  List<Override> overrides = const [],
}) async {
  final log = await startApp(
    tester,
    prepare: prepare,
    speech: speech,
    photos: photos,
    overrides: overrides,
  );
  await tester.goTo(AppRoutes.log);
  await tester.settle();
  return log;
}

extension LogTester on WidgetTester {
  /// Types [text] in the composer and sends it.
  Future<void> say(String text) async {
    await enterText(find.byType(TextField).last, text);
    await pump();
    await tap(find.byTooltip('Send').last);
    await settle();
  }

  /// Taps the processed message that says [text], to open or fold it.
  Future<void> openProcessed(String text) async {
    await tap(
      find
          .descendant(of: find.byType(ProcessedCard), matching: find.text(text))
          .last,
    );
    await settle();
  }
}
