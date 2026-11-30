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
  final training = ref.read(apiProvider).training;
  int? first;
  int? remaining;
  try {
    var status = await training.postWorkoutsBurnsStart();
    var lowest = status.remaining ?? 0;
    var still = Duration.zero;
    var restarts = 0;
    while (true) {
      remaining = status.remaining ?? 0;
      first ??= remaining;
      onProgress?.call(remaining);
      if (remaining == 0) break;
      if (remaining < lowest) {
        lowest = remaining;
        still = Duration.zero;
        restarts = 0;
      }
      if (!(status.running ?? false) && still >= restartAfter) {
        if (restarts == 2) break;
        restarts++;
        still = Duration.zero;
        status = await training.postWorkoutsBurnsStart();
        continue;
      }
      await Future<void>.delayed(every);
      if (stop?.call() ?? false) break;
      still += every;
      status = await training.getWorkoutsBurnsStatus();
    }
  } on Exception {
    // The server carries on, or the app starts it again when it next opens.
  }
  if (ref.mounted && first != null && (remaining ?? first) < first) {
    ref.read(entriesChangedProvider.notifier).changed();
  }
  return remaining;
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
