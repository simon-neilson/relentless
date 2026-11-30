import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../core/clock.dart';
import '../core/sync/sync_status.dart';
import '../features/log/log_queue.dart';
import '../l10n/app_localizations.dart';
import '../theme/tokens.g.dart';
import 'bottom_insets.dart';

/// Shown only while something waits to sync (DESIGN `SyncPill`, SPEC
/// NFR-UX-06): "Offline · 3 on phone", or "Syncing 3" while it sends, in
/// muted colours, since waiting isn't a problem. When the queue clears it
/// says "Synced" for 2 seconds, then goes. Tapping it opens the sync sheet.
class SyncPill extends ConsumerStatefulWidget {
  const SyncPill({super.key, this.padding = EdgeInsets.zero});

  /// Around the pill, only while it shows.
  final EdgeInsetsGeometry padding;

  @override
  ConsumerState<SyncPill> createState() => _SyncPillState();
}

class _SyncPillState extends ConsumerState<SyncPill> {
  bool _justSynced = false;
  Timer? _hide;

  @override
  void dispose() {
    _hide?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final status = ref.watch(pendingSyncProvider);
    ref.listen(pendingSyncProvider.select((s) => s.waiting), (was, now) {
      if ((was ?? 0) > 0 && now == 0) {
        setState(() => _justSynced = true);
        _hide?.cancel();
        _hide = Timer(const Duration(seconds: 2), () {
          if (mounted) setState(() => _justSynced = false);
        });
      } else if (now > 0 && _justSynced) {
        setState(() => _justSynced = false);
      }
    });
    if (status.waiting == 0 && !_justSynced) return const SizedBox.shrink();
    final synced = status.waiting == 0;
    final sending = status.syncing || (status.online && !synced);
    final label = synced
        ? l10n.syncPillSynced
        : sending
        ? l10n.syncPillSyncing(status.waiting)
        : l10n.syncPillOffline(status.waiting);
    final colour = synced ? TokenColors.accentLight : TokenColors.textMuted;
    return Padding(
      padding: widget.padding,
      child: _pill(
        l10n,
        status,
        synced: synced,
        sending: sending,
        label: label,
        colour: colour,
      ),
    );
  }

  Widget _pill(
    AppLocalizations l10n,
    PendingSync status, {
    required bool synced,
    required bool sending,
    required String label,
    required Color colour,
  }) {
    return Semantics(
      button: !synced,
      liveRegion: true,
      label: synced
          ? l10n.syncPillSynced
          : l10n.syncPillSemantics(status.waiting),
      excludeSemantics: true,
      child: InkWell(
        borderRadius: BorderRadius.circular(TokenRadius.pill),
        onTap: synced ? null : () => showSyncSheet(context),
        child: Container(
          height: 32,
          padding: const EdgeInsets.symmetric(horizontal: TokenSpace.s10),
          decoration: BoxDecoration(
            color: TokenColors.surfacePill,
            borderRadius: BorderRadius.circular(TokenRadius.pill),
            border: Border.all(
              color: TokenColors.borderGlass,
              width: TokenColors.borderGlassWidth,
            ),
          ),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              if (synced)
                Icon(LucideIcons.check, size: 14, color: colour)
              else if (sending)
                SizedBox.square(
                  dimension: 14,
                  child: CircularProgressIndicator(
                    strokeWidth: 1.5,
                    color: colour,
                  ),
                )
              else
                Icon(LucideIcons.cloudOff, size: 14, color: colour),
              const SizedBox(width: TokenSpace.s4),
              Text(
                label,
                style: TokenText.caption.copyWith(
                  color: colour,
                  fontWeight: FontWeight.w600,
                  fontFeatures: const [FontFeature.tabularFigures()],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// What's waiting on the phone, what happens next, and Sync now.
Future<void> showSyncSheet(BuildContext context) => showAppSheet<void>(
  context: context,
  isScrollControlled: true,
  builder: (context) => const _SyncSheet(),
);

class _SyncSheet extends ConsumerWidget {
  const _SyncSheet();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final status = ref.watch(pendingSyncProvider);
    final queue = ref.watch(logQueueProvider);
    final now = ref.read(clockProvider)();
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    String when(DateTime at) {
      final local = at.toLocal();
      final time = DateFormat('h:mm a').format(local).toLowerCase();
      final sameDay =
          local.year == now.year &&
          local.month == now.month &&
          local.day == now.day;
      return sameDay ? time : '${DateFormat('EEE d MMM').format(local)}, $time';
    }

    return SafeArea(
      child: ConstrainedBox(
        constraints: BoxConstraints(
          maxHeight: MediaQuery.sizeOf(context).height * 0.7,
        ),
        child: ListView(
          shrinkWrap: true,
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s16,
            TokenLayout.screenPaddingX,
            TokenSpace.s16,
          ),
          children: [
            Text(
              status.waiting == 0
                  ? l10n.syncSheetAllSynced
                  : status.online
                  ? l10n.syncSheetTitleSyncing
                  : l10n.syncSheetTitleOffline,
              style: TokenText.title,
            ),
            const SizedBox(height: TokenSpace.s8),
            Text(l10n.syncSheetExplain, style: muted),
            const SizedBox(height: TokenSpace.s12),
            for (final log in queue.items)
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: Icon(switch (log.kind) {
                  QueuedKind.message => LucideIcons.messageSquare,
                  QueuedKind.photos => LucideIcons.camera,
                  QueuedKind.favourite => LucideIcons.star,
                }, color: TokenColors.textMuted),
                title: Text(
                  switch (log.kind) {
                    QueuedKind.photos when (log.text ?? '').isEmpty =>
                      l10n.syncSheetPhotos(log.photoCount),
                    _ => log.text ?? '',
                  },
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                ),
                subtitle: Text(
                  queue.sendingId == log.id
                      ? l10n.syncQueuedSending
                      : when(log.saidAt),
                  style: muted,
                ),
              ),
            if (status.workoutChanges > 0)
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: const Icon(
                  LucideIcons.dumbbell,
                  color: TokenColors.textMuted,
                ),
                title: Text(l10n.syncSheetWorkout(status.workoutChanges)),
                subtitle: Text(l10n.syncSheetWorkoutNote, style: muted),
              ),
            const SizedBox(height: TokenSpace.s12),
            if (status.waiting > 0)
              Align(
                alignment: AlignmentDirectional.centerStart,
                child: OutlinedButton.icon(
                  icon: status.syncing
                      ? const SizedBox.square(
                          dimension: 16,
                          child: CircularProgressIndicator(strokeWidth: 2),
                        )
                      : const Icon(LucideIcons.refreshCw, size: 16),
                  label: Text(l10n.syncSheetSyncNow),
                  onPressed: status.syncing
                      ? null
                      : () {
                          // The pill shows how it goes.
                          Navigator.of(context).pop();
                          unawaited(
                            ref.read(syncRunnerProvider.notifier).syncNow(),
                          );
                        },
                ),
              ),
          ],
        ),
      ),
    );
  }
}
