import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../train/watch_settings.dart';
import '../update/app_update.dart';

/// Settings → Watch (FR-WATCH-11): whether the watch is connected and up to
/// date, how it behaves during sessions, and how to put the app on it. Kept
/// on the phone, since they're about this phone and its watch. Never the
/// watch's name, which often holds a person's name.
class WatchSettingsScreen extends ConsumerWidget {
  const WatchSettingsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final settings = ref.watch(watchSettingsProvider);
    final controller = ref.read(watchSettingsProvider.notifier);
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.watchTitle),
        ),
        body: RefreshIndicator(
          onRefresh: () => ref.refresh(watchStatusProvider.future),
          child: ListView(
            padding: const EdgeInsets.fromLTRB(
              TokenLayout.screenPaddingX,
              TokenSpace.s8,
              TokenLayout.screenPaddingX,
              TokenSpace.s24,
            ).clearSystemBar(context),
            children: [
              const _Status(),
              const SizedBox(height: TokenSpace.s24),
              SectionLabel(l10n.watchSettingsLabel),
              const SizedBox(height: TokenSpace.s8),
              GlassCard(
                padding: EdgeInsets.zero,
                child: Column(
                  children: [
                    SwitchListTile(
                      value: settings.buzzOnWatch,
                      onChanged: controller.setBuzzOnWatch,
                      secondary: const Icon(LucideIcons.vibrate),
                      title: Text(l10n.watchBuzzOnWatch),
                      subtitle: Text(l10n.watchBuzzOnWatchBody),
                    ),
                    const Divider(height: 1),
                    SwitchListTile(
                      value: settings.heartRate,
                      onChanged: controller.setHeartRate,
                      secondary: const Icon(LucideIcons.heartPulse),
                      title: Text(l10n.watchHeartRate),
                      subtitle: Text(l10n.watchHeartRateBody),
                    ),
                    const Divider(height: 1),
                    SwitchListTile(
                      value: settings.askEffort,
                      onChanged: controller.setAskEffort,
                      secondary: const Icon(LucideIcons.gauge),
                      title: Text(l10n.watchAskEffort),
                      subtitle: Text(l10n.watchAskEffortBody),
                    ),
                    const Divider(height: 1),
                    SwitchListTile(
                      value: settings.keepScreenOn,
                      onChanged: controller.setKeepScreenOn,
                      secondary: const Icon(LucideIcons.sun),
                      title: Text(l10n.watchKeepScreenOn),
                      subtitle: Text(l10n.watchKeepScreenOnBody),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: TokenSpace.s24),
              GlassCard(
                padding: EdgeInsets.zero,
                child: ListTile(
                  leading: const Icon(LucideIcons.download),
                  title: Text(l10n.watchInstall),
                  subtitle: Text(l10n.watchInstallSubtitle),
                  trailing: const Icon(LucideIcons.chevronRight),
                  onTap: () => showWatchInstallGuide(context),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Whether the watch is connected and up to date.
class _Status extends ConsumerWidget {
  const _Status();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final status = ref.watch(watchStatusProvider);
    // The server's word on the watch app's build (FR-UPD-06).
    final watchUpdate = ref.watch(appUpdateProvider.select((u) => u.watch));
    final (icon, text, good) = switch (status) {
      AsyncData(value: final s?)
          when s.installed && watchUpdate == UpdateLevel.needed =>
        (LucideIcons.circleAlert, l10n.watchStatusUpdateNeeded, false),
      AsyncData(value: final s?) when s.installed && !s.reachable => (
        LucideIcons.watch,
        l10n.watchStatusAway,
        false,
      ),
      AsyncData(value: final s?)
          when s.installed &&
              (!s.upToDate || watchUpdate == UpdateLevel.available) =>
        (LucideIcons.circleAlert, l10n.watchStatusUpdate, false),
      AsyncData(value: final s?) when s.installed => (
        LucideIcons.circleCheck,
        l10n.watchStatusReady,
        true,
      ),
      AsyncData(value: final s?) when s.paired => (
        LucideIcons.watch,
        l10n.watchStatusNotInstalled,
        false,
      ),
      AsyncData() ||
      AsyncError() => (LucideIcons.watch, l10n.watchStatusNoWatch, false),
      _ => (LucideIcons.watch, l10n.watchStatusChecking, false),
    };
    return GlassCard(
      child: Row(
        children: [
          Icon(
            icon,
            color: good ? TokenColors.statusGood : TokenColors.textMuted,
          ),
          const SizedBox(width: TokenSpace.s12),
          Expanded(child: Text(text, style: TokenText.body)),
        ],
      ),
    );
  }
}

/// "Put Relentless on your watch" (FR-WATCH-11): the steps to install the
/// watch app from a computer, while it isn't in the Play Store.
Future<void> showWatchInstallGuide(BuildContext context) => showAppSheet<void>(
  context: context,
  isScrollControlled: true,
  builder: (context) {
    final l10n = AppLocalizations.of(context);
    final steps = [
      l10n.watchInstallStep1,
      l10n.watchInstallStep2,
      l10n.watchInstallStep3,
      l10n.watchInstallStep4,
      l10n.watchInstallStep5,
    ];
    return SafeArea(
      child: ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.all(TokenSpace.s16),
        children: [
          Text(l10n.watchInstall, style: TokenText.title),
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.watchInstallIntro,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s16),
          for (final (i, step) in steps.indexed) ...[
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                SizedBox(
                  width: TokenSpace.s24,
                  child: Text(
                    '${i + 1}',
                    style: TokenText.body.copyWith(
                      color: TokenColors.accentLight,
                    ),
                  ),
                ),
                Expanded(child: Text(step, style: TokenText.body)),
              ],
            ),
            const SizedBox(height: TokenSpace.s12),
          ],
          const SizedBox(height: TokenSpace.s4),
          OutlinedButton.icon(
            icon: const Icon(LucideIcons.copy),
            label: Text(l10n.watchInstallCopy),
            onPressed: () async {
              final messenger = ScaffoldMessenger.of(context);
              await Clipboard.setData(const ClipboardData(text: watchApkUrl));
              messenger.showSnackBar(
                SnackBar(content: Text(l10n.watchInstallCopied)),
              );
            },
          ),
        ],
      ),
    );
  },
);
