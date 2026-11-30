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

final sessionBurnsProvider = Provider<Future<int> Function()>(
  (ref) =>
      () => estimateSessionBurns(ref),
);

/// Asks for any burns still to estimate when the signed-in app opens and each
/// time it comes back to the front, so sessions logged before the coach did
/// this, or whose estimate failed, catch up.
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
      await ref.read(sessionBurnsProvider)();
    } finally {
      _running = false;
    }
  }

  @override
  Widget build(BuildContext context) => widget.child;
}
