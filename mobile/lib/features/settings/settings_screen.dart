import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../auth/demo_account.dart';
import '../auth/session.dart';
import '../health_connect/sync/health_sync_controller.dart';
import '../key/key_unlock.dart';
import '../lock/app_lock_settings.dart';
import '../lock/device_auth.dart';
import '../money/money_data.dart';
import '../reminders/reminders_section.dart';
import '../train/rest_buzz_section.dart';
import '../train/watch_link.dart';
import '../train/watch_settings.dart';
import 'advanced_tools.dart';
import 'connection_health/connection_health.dart';
import 'connection_health/connection_health_screen.dart';
import 'money_settings_card.dart';
import 'own_ai/own_ai.dart';

/// Whether the phone can check a fingerprint, face or screen lock at all.
final _canLockProvider = FutureProvider.autoDispose<bool>(
  (ref) => ref.watch(deviceAuthProvider).isAvailable(),
);

/// Settings (FR-SET-01). For now: the app lock, reminders, the rest timer's
/// vibration, Health Connect, your own AI (FR-OWN-11), connection health
/// (FR-SET-05), signed-in devices (FR-WEB-04), the tour replay and signing
/// out.
class SettingsScreen extends ConsumerWidget {
  const SettingsScreen({super.key});

  /// The choices for the lock timeout, in minutes, within the setting's 0–60.
  static const _lockAfterChoices = [0, 1, 5, 15, 30, 60];

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final lock = ref.watch(appLockSettingsProvider);
    final canLock = ref.watch(_canLockProvider).value ?? true;
    final advanced = ref.watch(advancedToolsProvider);
    // A demo account can't connect anything real, change its shared key or
    // sign others out (FR-ACC-12).
    final demo = ref.watch(demoAccountProvider);
    // Your key shows once Private is offered, or the account is Private
    // (SPEC §4.23): until then nothing about it changes for anyone.
    final key = ref.watch(keyStatusProvider).value;
    final showKey =
        key != null &&
        (key.privateOffered == true ||
            key.custody == KeyStatusResponseCustody.private) &&
        !demo;

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.profileSettingsTitle),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: [
            SectionLabel(l10n.settingsSecurity),
            const SizedBox(height: TokenSpace.s8),
            GlassCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  SwitchListTile(
                    value: lock.enabled && canLock,
                    onChanged: canLock
                        ? (on) => _setLockEnabled(context, ref, on)
                        : null,
                    secondary: const Icon(LucideIcons.fingerprint),
                    title: Text(l10n.settingsAppLock),
                    subtitle: Text(
                      canLock
                          ? l10n.settingsAppLockBody
                          : l10n.settingsAppLockUnavailable,
                    ),
                  ),
                  if (lock.enabled && canLock) ...[
                    const Divider(height: 1),
                    ListTile(
                      leading: const Icon(LucideIcons.timer),
                      title: Text(l10n.settingsLockAfter),
                      trailing: Text(
                        _lockAfterLabel(l10n, lock.timeoutMinutes),
                        style: TokenText.bodyS.copyWith(
                          color: TokenColors.accentLight,
                        ),
                      ),
                      onTap: () =>
                          _chooseLockAfter(context, ref, lock.timeoutMinutes),
                    ),
                  ],
                  if (showKey) ...[
                    const Divider(height: 1),
                    ListTile(
                      leading: const Icon(LucideIcons.keyRound),
                      title: Text(l10n.keyTitle),
                      subtitle: Text(l10n.keySettingsSubtitle),
                      trailing: const Icon(LucideIcons.chevronRight),
                      onTap: () => context.push(AppRoutes.yourKey),
                    ),
                  ],
                ],
              ),
            ),
            const SizedBox(height: TokenSpace.s24),
            SectionLabel(l10n.menuSettingsTitle),
            const SizedBox(height: TokenSpace.s8),
            GlassCard(
              padding: EdgeInsets.zero,
              child: ListTile(
                leading: const Icon(LucideIcons.panelBottom),
                title: Text(l10n.menuSettingsTitle),
                subtitle: Text(l10n.menuSettingsSubtitle),
                trailing: const Icon(LucideIcons.chevronRight),
                onTap: () => context.push(AppRoutes.settingsMenu),
              ),
            ),
            const SizedBox(height: TokenSpace.s24),
            const RemindersSection(),
            const SizedBox(height: TokenSpace.s24),
            const RestBuzzSection(),
            const SizedBox(height: TokenSpace.s24),
            if (_watchShown(ref)) ...[
              GlassCard(
                padding: EdgeInsets.zero,
                child: ListTile(
                  leading: const Icon(LucideIcons.watch),
                  title: Text(l10n.settingsWatch),
                  subtitle: Text(l10n.settingsWatchSubtitle),
                  trailing: const Icon(LucideIcons.chevronRight),
                  onTap: () => context.push(AppRoutes.watchSettings),
                ),
              ),
              const SizedBox(height: TokenSpace.s24),
            ],
            if (!demo) ...[
              SectionLabel(l10n.settingsDeviceData),
              const SizedBox(height: TokenSpace.s8),
              GlassCard(
                padding: EdgeInsets.zero,
                child: ListTile(
                  leading: const Icon(LucideIcons.heartPulse),
                  title: Text(l10n.settingsHealthConnect),
                  subtitle: Text(
                    ref.watch(healthSyncProvider).connected
                        ? l10n.settingsHealthConnectOn
                        : l10n.settingsHealthConnectOff,
                  ),
                  trailing: const Icon(LucideIcons.chevronRight),
                  onTap: () => context.push(AppRoutes.healthConnect),
                ),
              ),
              const SizedBox(height: TokenSpace.s8),
              GlassCard(
                padding: EdgeInsets.zero,
                child: ListTile(
                  leading: const Icon(LucideIcons.plug),
                  title: Text(l10n.settingsSources),
                  subtitle: Text(l10n.settingsSourcesSubtitle),
                  trailing: const Icon(LucideIcons.chevronRight),
                  onTap: () => context.push(AppRoutes.sources),
                ),
              ),
            ],
            if (ref.watch(moneyOfferedProvider)) ...[
              const SizedBox(height: TokenSpace.s24),
              SectionLabel(l10n.moneyTitle),
              const SizedBox(height: TokenSpace.s8),
              const MoneySettingsCard(),
            ],
            if (!demo && ref.watch(ownAiOfferedProvider)) ...[
              const SizedBox(height: TokenSpace.s24),
              SectionLabel(l10n.settingsAi),
              const SizedBox(height: TokenSpace.s8),
              GlassCard(
                padding: EdgeInsets.zero,
                child: ListTile(
                  leading: const Icon(LucideIcons.sparkles),
                  title: Text(l10n.ownAiTitle),
                  subtitle: Text(_ownAiSubtitle(l10n, ref)),
                  trailing: const Icon(LucideIcons.chevronRight),
                  onTap: () => context.push(AppRoutes.ownAi),
                ),
              ),
            ],
            const SizedBox(height: TokenSpace.s24),
            SectionLabel(l10n.settingsConnection),
            const SizedBox(height: TokenSpace.s8),
            GlassCard(
              padding: EdgeInsets.zero,
              child: ListTile(
                leading: const Icon(LucideIcons.activity),
                title: Text(l10n.healthTitle),
                subtitle: Text(_healthSubtitle(l10n, ref)),
                trailing: const Icon(LucideIcons.chevronRight),
                onTap: () => context.push(AppRoutes.connectionHealth),
              ),
            ),
            const SizedBox(height: TokenSpace.s24),
            SectionLabel(l10n.settingsAdvanced),
            const SizedBox(height: TokenSpace.s8),
            GlassCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  SwitchListTile(
                    value: advanced,
                    onChanged: ref.read(advancedToolsProvider.notifier).set,
                    secondary: const Icon(LucideIcons.wrench),
                    title: Text(l10n.settingsAdvancedTools),
                    subtitle: Text(l10n.settingsAdvancedToolsBody),
                  ),
                  if (advanced) ...[
                    const Divider(height: 1),
                    ListTile(
                      leading: const Icon(LucideIcons.calculator),
                      title: Text(l10n.calcTitle),
                      subtitle: Text(l10n.calcSettingsSubtitle),
                      onTap: () => context.push(AppRoutes.calculations),
                    ),
                  ],
                ],
              ),
            ),
            const SizedBox(height: TokenSpace.s24),
            SectionLabel(l10n.settingsAccount),
            const SizedBox(height: TokenSpace.s8),
            GlassCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  if (!demo) ...[
                    ListTile(
                      leading: const Icon(LucideIcons.monitorSmartphone),
                      title: Text(l10n.devicesTitle),
                      subtitle: Text(l10n.devicesSettingsSubtitle),
                      trailing: const Icon(LucideIcons.chevronRight),
                      onTap: () => context.push(AppRoutes.signedInDevices),
                    ),
                    const Divider(height: 1),
                  ],
                  ListTile(
                    leading: const Icon(LucideIcons.map),
                    title: Text(l10n.settingsTour),
                    onTap: () => context.push(AppRoutes.tour),
                  ),
                  const Divider(height: 1),
                  ListTile(
                    leading: const Icon(LucideIcons.logOut),
                    title: Text(l10n.signOut),
                    onTap: () => ref.read(sessionProvider.notifier).signOut(),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  /// Which AI runs the coach now (FR-OWN-11).
  /// Settings → Watch shows once the watch link is on (FR-WATCH-12) and a
  /// watch is connected to this phone, with or without the app on it yet,
  /// so the install steps are there to find (FR-WATCH-11).
  bool _watchShown(WidgetRef ref) =>
      ref.watch(watchEnabledProvider) &&
      (ref.watch(watchStatusProvider).value?.paired ?? false);

  String _ownAiSubtitle(AppLocalizations l10n, WidgetRef ref) {
    final connection = ref.watch(ownAiStatusProvider).value?.connection;
    return connection == null
        ? l10n.ownAiSettingsOff
        : l10n.ownAiSettingsOn(connection.providerLabel ?? '');
  }

  /// The last check's summary this run, or what the check does.
  String _healthSubtitle(AppLocalizations l10n, WidgetRef ref) {
    final report = ref.watch(connectionHealthProvider).report;
    if (report == null) return l10n.healthSettingsSubtitle;
    final status = overallStatus(
      report,
      healthSections(l10n, report, now: DateTime.now()),
    );
    return l10n.healthSettingsLast(
      overallWords(l10n, status),
      healthTime(report.checkedAt),
    );
  }

  String _lockAfterLabel(AppLocalizations l10n, int minutes) =>
      minutes == 0 ? l10n.lockAfterImmediately : l10n.lockAfterMinutes(minutes);

  Future<void> _setLockEnabled(
    BuildContext context,
    WidgetRef ref,
    bool enabled,
  ) async {
    final l10n = AppLocalizations.of(context);
    // Turning the lock off needs the same check as unlocking.
    if (!enabled) {
      final confirmed = await ref
          .read(deviceAuthProvider)
          .authenticate(l10n.lockReason);
      if (!confirmed) return;
    }
    if (!context.mounted) return;
    await _save(
      context,
      () => ref.read(appLockSettingsProvider.notifier).update(enabled: enabled),
    );
  }

  Future<void> _chooseLockAfter(
    BuildContext context,
    WidgetRef ref,
    int current,
  ) async {
    final l10n = AppLocalizations.of(context);
    final chosen = await showAppSheet<int>(
      context: context,
      isScrollControlled: true,
      builder: (context) => SafeArea(
        // Scrolls when the text is large.
        child: ListView(
          shrinkWrap: true,
          children: [
            for (final minutes in _lockAfterChoices)
              ListTile(
                title: Text(_lockAfterLabel(l10n, minutes)),
                trailing: minutes == current
                    ? const Icon(
                        LucideIcons.check,
                        color: TokenColors.accentLight,
                      )
                    : null,
                selected: minutes == current,
                onTap: () => Navigator.of(context).pop(minutes),
              ),
          ],
        ),
      ),
    );
    if (chosen == null || chosen == current || !context.mounted) return;
    await _save(
      context,
      () => ref
          .read(appLockSettingsProvider.notifier)
          .update(timeoutMinutes: chosen),
    );
  }

  Future<void> _save(
    BuildContext context,
    Future<void> Function() change,
  ) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await change();
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }
}
