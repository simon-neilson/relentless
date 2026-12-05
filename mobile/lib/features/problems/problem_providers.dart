import 'dart:async';

import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../core/build_info.dart';
import '../../core/problems/problem_reporter.dart';
import '../../routing/app_router.dart';
import '../auth/session.dart';

/// The app's [ProblemReporter] (SPEC FR-ADM-15). The app watches it, so it
/// runs for as long as the app does; it sends what's waiting when the app goes
/// to the background, as well as every 30 seconds.
final problemReporterProvider = Provider<ProblemReporter>((ref) {
  final reporter = ProblemReporter(
    send: (request) =>
        ref.read(apiProvider).problems.postMeProblems(body: request),
    screen: () =>
        ref.read(routerProvider).routeInformationProvider.value.uri.path,
    canSend: () => ref.read(sessionProvider) == SessionStatus.signedIn,
    build: buildLabel(),
  );
  ProblemReporter.current = reporter;
  final lifecycle = AppLifecycleListener(
    onPause: () => unawaited(reporter.flush()),
    onHide: () => unawaited(reporter.flush()),
  );
  ref.onDispose(() {
    lifecycle.dispose();
    reporter.dispose();
  });
  return reporter;
});

/// This build's version and commit on one line, such as `0.1.0+29411234 a1b2c3d`.
String buildLabel() => [
  BuildInfo.version,
  BuildInfo.commit,
].where((part) => part.isNotEmpty).join(' ');
