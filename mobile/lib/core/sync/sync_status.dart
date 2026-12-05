import 'dart:async';
import 'dart:math';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../features/log/log_chat.dart';
import '../../features/log/log_queue.dart';
import '../../features/train/live_session.dart';
import '../clock.dart';
import 'change_check.dart';
import 'connection.dart';

/// What's waiting on the phone to sync, for the sync pill and sheet
/// (NFR-UX-06). Waiting is a normal state, not a failure.
class PendingSync {
  const PendingSync({
    required this.online,
    required this.logs,
    required this.workoutChanges,
    required this.syncing,
    this.lastSyncedAt,
  });

  /// Whether the last call reached Relentless.
  final bool online;

  /// Log messages, photos and favourites waiting to be sent.
  final int logs;

  /// Changes to a gym session waiting to be sent: its start, sets, finish.
  final int workoutChanges;

  /// Something is on its way now.
  final bool syncing;

  /// When the phone last finished sending everything, this run of the app.
  final DateTime? lastSyncedAt;

  /// Everything waiting.
  int get waiting => logs + workoutChanges;
}

final pendingSyncProvider = Provider<PendingSync>((ref) {
  final queue = ref.watch(logQueueProvider);
  final session = ref.watch(
    liveSessionProvider.select((s) => (s.pending, s.syncing)),
  );
  return PendingSync(
    online: ref.watch(onlineProvider),
    logs: queue.items.length,
    workoutChanges: session.$1,
    syncing: queue.sendingId != null || session.$2,
    lastSyncedAt: ref.watch(syncRunnerProvider),
  );
});

/// Sends what's waiting whenever it can (NFR-UX-06): when the app opens or
/// comes back to the front, as soon as any call reaches the server again,
/// and, while it can't, on a timer that backs off from 10 seconds to 2
/// minutes. Its state is when everything last finished sending.
final syncRunnerProvider = NotifierProvider<SyncRunner, DateTime?>(
  SyncRunner.new,
);

class SyncRunner extends Notifier<DateTime?> {
  Future<void>? _running;
  Timer? _retry;
  int _failures = 0;

  @override
  DateTime? build() {
    ref.onDispose(() => _retry?.cancel());
    // Back online: send at once rather than waiting for the timer.
    ref.listen(onlineProvider, (was, now) {
      if (was == false && now) unawaited(syncNow());
    });
    return null;
  }

  int get _waiting =>
      ref.read(logQueueProvider).items.length +
      ref.read(liveSessionProvider).pending;

  /// Sends everything waiting, workouts first, then logs. Safe to call any
  /// time; a call while it runs joins that run.
  Future<void> syncNow() =>
      _running ??= _sync().whenComplete(() => _running = null);

  /// With nothing waiting, asks what changed elsewhere (FR-SYNC-03). Right
  /// after the phone's own changes have gone it asks [now].
  Future<void> _checkChanges({bool now = false}) =>
      ref.read(changeCheckProvider.notifier).check(now: now);

  Future<void> _sync() async {
    _retry?.cancel();
    final before = _waiting;
    if (before == 0) return _checkChanges();
    await ref.read(liveSessionProvider.notifier).sync();
    if (!ref.mounted) return;
    if (ref.read(logQueueProvider).items.isNotEmpty) {
      await ref.read(logChatProvider.notifier).flushQueue();
    }
    if (!ref.mounted) return;
    final after = _waiting;
    if (after == 0) {
      _failures = 0;
      state = ref.read(clockProvider)();
      return _checkChanges(now: true);
    }
    // Something is still waiting: on the connection, the server, or an
    // answer to the coach's question. Try again later.
    if (after < before) _failures = 0;
    _failures++;
    final seconds = min(120, 10 * pow(2, _failures - 1).toInt());
    _retry = Timer(Duration(seconds: seconds), () => unawaited(syncNow()));
  }
}

/// Starts the [SyncRunner] with the signed-in app, and syncs each time the
/// app comes back to the front.
class SyncOnOpen extends ConsumerStatefulWidget {
  const SyncOnOpen({super.key, required this.child});

  final Widget child;

  @override
  ConsumerState<SyncOnOpen> createState() => _SyncOnOpenState();
}

class _SyncOnOpenState extends ConsumerState<SyncOnOpen>
    with WidgetsBindingObserver {
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    WidgetsBinding.instance.addPostFrameCallback((_) => _sync());
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) _sync();
  }

  void _sync() {
    if (mounted) unawaited(ref.read(syncRunnerProvider.notifier).syncNow());
  }

  @override
  Widget build(BuildContext context) {
    // Kept alive, listening for the connection, while the app runs.
    ref.watch(syncRunnerProvider);
    return widget.child;
  }
}
