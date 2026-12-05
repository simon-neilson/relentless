import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_config.dart';
import '../../api/api_providers.dart';
import '../log/day_data.dart';

/// Asks the coach to estimate the burn of finished gym sessions that don't
/// have its estimate yet, or whose sets changed since (FR-TRN-14). The server
/// does a few at a time, so it asks again while some remain and progress is
/// being made. Returns how many were estimated; failures count as none, since
/// a session keeps its stand-in from its length until it works.
///
/// [rounds] caps how many times it asks: a few when the app opens, more after
/// past training was loaded (FR-TRN-26). [onProgress] hears, after each round,
/// how many have been estimated so far and how many remain.
Future<int> estimateSessionBurns(
  Ref ref, {
  int rounds = 5,
  void Function(int estimated, int remaining)? onProgress,
}) async {
  final training = ref.read(apiProvider).training;
  var total = 0;
  try {
    for (var round = 0; round < rounds; round++) {
      final burns = await training.postWorkoutsBurns(options: aiCall);
      final estimated = burns.estimated ?? 0;
      total += estimated;
      onProgress?.call(total, burns.remaining ?? 0);
      if (estimated == 0 || (burns.remaining ?? 0) == 0) break;
    }
  } on Exception {
    // Tried again the next time the app opens.
  }
  if (total > 0) ref.read(entriesChangedProvider.notifier).changed();
  return total;
}

/// Has the server work through the burns still to estimate (FR-TRN-14,
/// FR-TRN-26), so they finish even when the app is closed, and follows along
/// while [stop] says to keep going, checking [every] so often. [onProgress]
/// hears how many remain each time.
///
/// The server stops after a few batches that estimate nothing, such as when
/// AI is paused. If it isn't running while some remain and nothing has
/// moved for [restartAfter], it's started again, twice at most in a row
/// without progress. Returns how many remained when it stopped following,
/// or null if the server couldn't be reached.
Future<int?> followSessionBurns(
  Ref ref, {
  Duration every = const Duration(seconds: 3),
  Duration restartAfter = const Duration(seconds: 30),
  void Function(int remaining)? onProgress,
  bool Function()? stop,
}) async {
  final seen = _BurnsSeen();
  try {
    await _followBurns(
      ref,
      seen,
      every: every,
      restartAfter: restartAfter,
      onProgress: onProgress,
      stop: stop,
    );
  } on Exception {
    // The server carries on, or the app starts it again when it next opens.
  }
  final first = seen.first;
  if (ref.mounted && first != null && (seen.remaining ?? first) < first) {
    ref.read(entriesChangedProvider.notifier).changed();
  }
  return seen.remaining;
}

/// How many burns were left when following started, and at the last look.
class _BurnsSeen {
  int? first;
  int? remaining;
}

/// Whether the count is still coming down: the lowest it's been, how long
/// since it moved, and how many restarts since then.
class _BurnsStall {
  _BurnsStall(this.lowest);

  int lowest;
  Duration still = Duration.zero;
  int restarts = 0;

  /// A new low starts the wait and the restarts afresh.
  void saw(int remaining) {
    if (remaining < lowest) {
      lowest = remaining;
      still = Duration.zero;
      restarts = 0;
    }
  }
}

/// Follows the burns until none remain, [stop] says so, or the server has
/// been started again twice without progress. Notes what it sees in [seen].
Future<void> _followBurns(
  Ref ref,
  _BurnsSeen seen, {
  required Duration every,
  required Duration restartAfter,
  void Function(int remaining)? onProgress,
  bool Function()? stop,
}) async {
  final training = ref.read(apiProvider).training;
  var status = await training.postWorkoutsBurnsStart();
  final stall = _BurnsStall(status.remaining ?? 0);
  while (true) {
    final remaining = status.remaining ?? 0;
    seen.remaining = remaining;
    seen.first ??= remaining;
    onProgress?.call(remaining);
    if (remaining == 0) break;
    stall.saw(remaining);
    if (!(status.running ?? false) && stall.still >= restartAfter) {
      if (stall.restarts == 2) break;
      stall.restarts++;
      stall.still = Duration.zero;
      status = await training.postWorkoutsBurnsStart();
      continue;
    }
    await Future<void>.delayed(every);
    if (stop?.call() ?? false) break;
    stall.still += every;
    status = await training.getWorkoutsBurnsStatus();
  }
}

final sessionBurnsProvider = Provider<Future<int?> Function(bool Function())>(
  (ref) =>
      (stop) => followSessionBurns(
        ref,
        every: const Duration(seconds: 10),
        stop: stop,
      ),
);

/// Has the server work through any burns still to estimate when the signed-in
/// app opens and each time it comes back to the front, so sessions logged
/// before the coach did this, or whose estimate failed, catch up. It follows
/// along while the app is open, so the figures refresh when they're in.
class SessionBurnsOnOpen extends ConsumerStatefulWidget {
  const SessionBurnsOnOpen({super.key, required this.child});

  final Widget child;

  @override
  ConsumerState<SessionBurnsOnOpen> createState() => _SessionBurnsOnOpenState();
}

class _SessionBurnsOnOpenState extends ConsumerState<SessionBurnsOnOpen>
    with WidgetsBindingObserver {
  bool _running = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    WidgetsBinding.instance.addPostFrameCallback((_) => _estimate());
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) _estimate();
  }

  Future<void> _estimate() async {
    if (!mounted || _running) return;
    _running = true;
    try {
      await ref.read(sessionBurnsProvider)(() => !mounted);
    } finally {
      _running = false;
    }
  }

  @override
  Widget build(BuildContext context) => widget.child;
}
