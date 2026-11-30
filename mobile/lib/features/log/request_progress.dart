import 'dart:async';
import 'dart:math';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../ui/task_progress.dart';

/// Follows a long request while the app waits on it (NFR-UX-11): it names the
/// request with a [token] to pass as `progress`, and polls how far the server
/// has got until [stop].
///
/// A poll that finds nothing (before the request starts, or one that reached
/// another server) keeps what was known, and [onChange] still runs, so the
/// elapsed time moves on.
class RequestFollower {
  RequestFollower(
    this._client, {
    required this.onChange,
    this.every = pollEvery,
  });

  /// How often the server is asked.
  static const pollEvery = Duration(milliseconds: 800);

  final ProgressClient _client;
  final void Function() onChange;
  final Duration every;

  /// The token to send as the request's `progress`.
  final String token = newProgressToken();

  final Stopwatch _clock = Stopwatch();
  Timer? _timer;
  bool _polling = false;
  bool _stopped = false;

  /// What the server last said, if anything.
  RequestProgress? latest;

  Duration get elapsed => _clock.elapsed;

  void start() {
    _clock.start();
    _timer = Timer.periodic(every, (_) => _poll());
  }

  void stop() {
    _stopped = true;
    _timer?.cancel();
    _clock.stop();
  }

  Future<void> _poll() async {
    if (_polling || _stopped) return;
    _polling = true;
    try {
      final progress = await _client.getProgressByToken(token: token);
      if (!_stopped) latest = progress;
    } on Exception {
      // Keep what was known; the request itself says how it ended.
    } finally {
      _polling = false;
    }
    if (!_stopped) onChange();
  }
}

/// A random version 4 UUID, to name a request the app follows.
String newProgressToken([Random? random]) {
  final source = random ?? Random.secure();
  final bytes = List<int>.generate(16, (_) => source.nextInt(256));
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  final hex = [for (final byte in bytes) byte.toRadixString(16).padLeft(2, '0')]
      .join();
  return '${hex.substring(0, 8)}-${hex.substring(8, 12)}-'
      '${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}';
}

/// What the server says a request is doing, in plain words, as a [TaskStatus].
///
/// [before] counts steps the app does itself ahead of the server's, such as
/// sending the file, so they share one bar. With nothing from the server yet,
/// it's [waiting] at the first of the server's steps.
TaskStatus requestStatus(
  AppLocalizations l10n,
  RequestProgress? progress, {
  required String waiting,
  required int serverSteps,
  int before = 0,
  Duration? elapsed,
}) {
  final steps = before + (progress?.steps ?? serverSteps);
  if (progress == null || progress.stage == null) {
    return TaskStatus(
      label: waiting,
      fraction: before / steps,
      step: before + 1,
      steps: steps,
      elapsed: elapsed,
    );
  }
  final done = progress.done ?? 0;
  final total = progress.total ?? 0;
  final within = progress.finished == true
      ? 1.0
      : (total == 0 ? 0.0 : done / total);
  final step = before + (progress.step ?? 1);
  return TaskStatus(
    label: stageLabel(l10n, progress.stage!),
    detail: _count(l10n, progress.stage!, done, total, progress.detail),
    fraction: (step - 1 + within) / steps,
    step: step,
    steps: steps,
    elapsed: elapsed,
  );
}

/// A step, in plain words.
String stageLabel(AppLocalizations l10n, RequestProgressStage stage) =>
    switch (stage) {
      RequestProgressStage.readingFile => l10n.progressReadingFile,
      RequestProgressStage.findingDays => l10n.progressFindingDays,
      RequestProgressStage.savingImport => l10n.progressSavingImport,
      RequestProgressStage.readingRows => l10n.progressReadingRows,
      RequestProgressStage.checkingLogged => l10n.progressCheckingLogged,
      RequestProgressStage.buildingDraft => l10n.progressBuildingDraft,
      RequestProgressStage.fittingEntries => l10n.progressFittingEntries,
      RequestProgressStage.savingDraft => l10n.progressSavingDraft,
      RequestProgressStage.savingEntries => l10n.progressSavingEntries,
      RequestProgressStage.finishing => l10n.progressFinishing,
    };

/// The work within a step, counted, or null when it can't be.
String? _count(
  AppLocalizations l10n,
  RequestProgressStage stage,
  int done,
  int total,
  String? detail,
) {
  if (total == 0) return null;
  return switch (stage) {
    RequestProgressStage.readingFile ||
    RequestProgressStage.findingDays => switch (detail) {
      final name? when name.isNotEmpty => l10n.progressSheetNamed(
        (done + 1).clamp(1, total),
        total,
        name,
      ),
      _ => l10n.progressSheetOf(done.clamp(1, total), total),
    },
    RequestProgressStage.buildingDraft => l10n.progressDayOf(done, total),
    RequestProgressStage.savingDraft when total > 1 => l10n.progressPartOf(
      (done + 1).clamp(1, total),
      total,
    ),
    RequestProgressStage.savingEntries => l10n.progressEntriesOf(done, total),
    _ => null,
  };
}
