import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../../l10n/app_localizations.dart';
import '../../../routing/app_routes.dart';
import '../../auth/demo_account.dart';
import '../device_hub.dart';
import 'health_connect_screen.dart';
import 'health_sync.dart';
import 'health_sync_controller.dart';
import 'sync_types.dart';

/// Whether this phone can read steps again: it has a health hub and the
/// account isn't a demo one, whose steps come from made-up sources (FR-ACC-12).
bool canRefreshSteps(WidgetRef ref) =>
    !ref.watch(demoAccountProvider) && ref.watch(deviceHubProvider) != null;

/// Reads Health Connect again for a fresh step count, and says why when it
/// can't: a long press on Today's steps tile, or the refresh on the steps
/// chart (FR-TRD-09).
Future<void> refreshSteps(BuildContext context, WidgetRef ref) async {
  // A demo account's steps come from its made-up sources, not this phone
  // (FR-ACC-12).
  if (ref.read(demoAccountProvider)) return;
  final l10n = AppLocalizations.of(context);
  unawaited(HapticFeedback.selectionClick());
  final messenger = ScaffoldMessenger.of(context);
  void tell(String text, {bool setUp = false}) {
    messenger
      ..hideCurrentSnackBar()
      ..showSnackBar(
        SnackBar(
          content: Text(text),
          duration: const Duration(seconds: 6),
          persist: false,
          action: SnackBarAction(
            label: setUp ? l10n.stepsSetUp : l10n.stepsSyncDetails,
            onPressed: () => context.push(AppRoutes.healthConnect),
          ),
        ),
      );
  }

  // A phone without a health hub (an iPhone, for now) has nothing to read.
  if (ref.read(deviceHubProvider) == null) return;
  final sync = ref.read(healthSyncProvider);
  if (!sync.connected) {
    tell(l10n.stepsConnectHealthConnect, setUp: true);
    return;
  }
  if (sync.running) {
    tell(l10n.stepsSyncAlreadyRunning);
    return;
  }
  final run = await ref.read(healthSyncProvider.notifier).refreshToday();
  if (run == null) return;
  final steps = SyncType.steps.name;
  switch (run.outcome) {
    case SyncOutcome.unavailable:
      tell(l10n.syncRunUnavailable, setUp: true);
    case SyncOutcome.failed:
      tell(syncFailure(l10n, run));
    case SyncOutcome.done when run.typeErrors[steps] == 'not_permitted':
      tell(l10n.stepsNotPermitted, setUp: true);
    case SyncOutcome.done when run.typeErrors.containsKey(steps):
      tell(l10n.stepsReadFailed);
    case SyncOutcome.done when !run.readTypes.contains(steps):
      tell(l10n.stepsSwitchedOff, setUp: true);
    case SyncOutcome.done:
      break;
  }
}
