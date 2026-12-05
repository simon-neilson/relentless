import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/build_info.dart';
import '../../l10n/app_localizations.dart';
import '../settings/structure/setting_anchor.dart';
import 'app_update.dart';

/// Help & advanced → App version (SPEC FR-UPD-05): this build, the last
/// answer, and a tap to check again, or Update when a newer one is ready.
class AppVersionRow extends ConsumerWidget {
  const AppVersionRow({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final build = ref.watch(currentBuildProvider);
    final update = ref.watch(appUpdateProvider);
    final controller = ref.read(appUpdateProvider.notifier);
    final String version = build == null
        ? l10n.settingsAppVersionDev
        : '${BuildInfo.versionName ?? ''} ($build)'.trim();
    final status = build == null
        ? null
        : update.checking
        ? l10n.updateStatusChecking
        : update.failed
        ? l10n.updateCheckFailed
        : update.checkedAt == null && !update.needed
        ? l10n.updateStatusNotChecked
        : switch (update.app) {
            UpdateLevel.upToDate => l10n.updateStatusUpToDate,
            UpdateLevel.available => l10n.updateStatusAvailable,
            UpdateLevel.needed => l10n.updateStatusNeeded,
          };
    final newer = update.app != UpdateLevel.upToDate;
    return SettingAnchor(
      id: 'appVersion',
      child: ListTile(
        leading: const Icon(LucideIcons.download),
        title: Text(l10n.settingsAppVersion),
        subtitle: Text(
          status == null
              ? version
              : l10n.settingsAppVersionSubtitle(version, status),
        ),
        trailing: newer
            ? TextButton(
                onPressed: () => unawaited(_download(context, controller)),
                child: Text(l10n.updateStripAction),
              )
            : null,
        onTap: build == null || update.checking
            ? null
            : () => unawaited(_check(context, ref)),
      ),
    );
  }

  Future<void> _check(BuildContext context, WidgetRef ref) async {
    final messenger = ScaffoldMessenger.maybeOf(context);
    final upToDate = AppLocalizations.of(context).updateCheckUpToDate;
    await ref.read(appUpdateProvider.notifier).check(byHand: true);
    final now = ref.read(appUpdateProvider);
    if (!now.failed && now.app == UpdateLevel.upToDate) {
      messenger?.showSnackBar(SnackBar(content: Text(upToDate)));
    }
  }

  Future<void> _download(
    BuildContext context,
    AppUpdateController controller,
  ) async {
    final messenger = ScaffoldMessenger.maybeOf(context);
    final copied = AppLocalizations.of(context).updateLinkCopied;
    if (!await controller.download()) {
      messenger?.showSnackBar(SnackBar(content: Text(copied)));
    }
  }
}
