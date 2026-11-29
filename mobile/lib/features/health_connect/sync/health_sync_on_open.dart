import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import 'health_sync_controller.dart';

/// Syncs Health Connect when the signed-in app opens and each time it comes
/// back to the front (FR-DEV-03), if it's connected. The background sync
/// covers the time in between.
class HealthSyncOnOpen extends ConsumerStatefulWidget {
  const HealthSyncOnOpen({super.key, required this.child});

  final Widget child;

  @override
  ConsumerState<HealthSyncOnOpen> createState() => _HealthSyncOnOpenState();
}

class _HealthSyncOnOpenState extends ConsumerState<HealthSyncOnOpen>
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
    if (!mounted || !ref.read(healthSyncProvider).connected) return;
    // Errors show on the Health Connect screen; nothing here waits for it.
    ref.read(healthSyncProvider.notifier).syncOnOpen().ignore();
  }

  @override
  Widget build(BuildContext context) => widget.child;
}
