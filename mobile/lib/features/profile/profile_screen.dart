import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../auth/session.dart';
import '../coach/coverage.dart';
import '../health_connect/sync/health_sync_controller.dart';
import '../lock/app_lock_settings.dart';
import '../money/money_data.dart';
import '../reminders/own_reminders.dart';
import '../reminders/reminder_settings.dart';
import '../settings/structure/category_screen.dart';
import '../settings/structure/settings_places.dart';
import '../sharing/manager_only.dart';
import '../train/rest_buzz.dart';
import 'profile_setup.dart';

/// Profile and Settings in one level, opened from the avatar (SPEC §7.3,
/// FR-SET-10): your name, Search settings, at most eight categories, each
/// saying in one line what's set, then Sign out. It fits one screen.
class ProfileScreen extends ConsumerWidget {
  const ProfileScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final reach = SettingsReach.watch(ref);
    final name = ref.watch(profileProvider).value?.preferredName;
    final categories = [
      for (final category in settingsCategories)
        if (category.shownFor(reach)) category,
    ];
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(name == null || name.isEmpty ? l10n.profileTitle : name),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s4,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: [
            const SettingsSearchField(),
            const SizedBox(height: TokenSpace.s12),
            GlassCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  for (final (index, category) in categories.indexed) ...[
                    if (index > 0) const Divider(height: 1),
                    ListTile(
                      key: ValueKey('category.${category.id.name}'),
                      dense: true,
                      leading: Icon(category.icon),
                      title: Text(category.title(l10n), style: TokenText.body),
                      subtitle: Text(
                        _summary(context, ref, category.id, reach),
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                      ),
                      trailing: const Icon(LucideIcons.chevronRight),
                      onTap: () async {
                        await context.push(category.route());
                        // Coverage may have changed in Your coach.
                        ref.invalidate(overallCoverageProvider);
                      },
                    ),
                  ],
                ],
              ),
            ),
            if (ref.watch(managerOnlyProvider)) ...[
              const SizedBox(height: TokenSpace.s12),
              GlassCard(
                padding: EdgeInsets.zero,
                child: ListTile(
                  leading: const Icon(LucideIcons.userPlus),
                  title: Text(l10n.managerOnlyYourself, style: TokenText.body),
                  subtitle: Text(l10n.managerOnlyYourselfAbout),
                  trailing: const Icon(LucideIcons.chevronRight),
                  // The consents and setup they skipped come next (FR-SHR-01).
                  onTap: () =>
                      ref.read(managerOnlyProvider.notifier).set(false),
                ),
              ),
            ],
            const SizedBox(height: TokenSpace.s12),
            GlassCard(
              padding: EdgeInsets.zero,
              child: ListTile(
                dense: true,
                leading: const Icon(LucideIcons.logOut),
                title: Text(l10n.signOut, style: TokenText.body),
                onTap: () => ref.read(sessionProvider.notifier).signOut(),
              ),
            ),
          ],
        ),
      ),
    );
  }

  /// What's set in a category, in one line (FR-SET-10).
  String _summary(
    BuildContext context,
    WidgetRef ref,
    SettingValueCategory category,
    SettingsReach reach,
  ) {
    final l10n = AppLocalizations.of(context);
    switch (category) {
      case SettingValueCategory.details:
        final profile = ref.watch(profileProvider).value;
        final weekStart = UpdateProfileRequestWeekStart.values
            .where((d) => d.value == profile?.weekStart?.value)
            .firstOrNull;
        if (profile == null || weekStart == null) {
          return l10n.settingsSumDetailsEmpty;
        }
        final unit = profile.gymWeightUnit == ProfileResponseGymWeightUnit.lb
            ? l10n.trainLb
            : l10n.trainKg;
        return l10n.settingsSumDetails(
          unit,
          weekdayName(Localizations.localeOf(context).toString(), weekStart),
        );
      case SettingValueCategory.coach:
        return switch (ref.watch(overallCoverageProvider).value) {
          0 => l10n.settingsSumCoachNone,
          final percent? when percent >= 100 => l10n.settingsSumCoachFull,
          final percent? => l10n.settingsSumCoach(percent),
          null => l10n.settingsSumCoachEmpty,
        };
      case SettingValueCategory.notifications:
        final coach = ref.watch(reminderSettingsProvider);
        final own = ref.watch(ownRemindersProvider);
        final on =
            [
              coach.morningEnabled,
              coach.eveningEnabled,
              coach.measurementsEnabled,
              coach.unloggedEnabled,
            ].where((on) => on).length +
            own.reminders.length;
        return own.quietHours.isEmpty
            ? l10n.settingsSumNotifications(on)
            : l10n.settingsSumNotificationsQuiet(on);
      case SettingValueCategory.training:
        return ref.watch(restBuzzProvider).vibrate
            ? l10n.settingsSumTrainingBuzz
            : l10n.settingsSumTrainingSilent;
      case SettingValueCategory.devices:
        if (reach.demo) return l10n.settingsSumDevicesDemo;
        return ref.watch(healthSyncProvider).connected
            ? l10n.settingsSumDevicesOn
            : l10n.settingsSumDevicesOff;
      case SettingValueCategory.privacy:
        return ref.watch(appLockSettingsProvider).enabled
            ? l10n.settingsSumPrivacyLocked
            : l10n.settingsSumPrivacyOpen;
      case SettingValueCategory.money:
        return ref.watch(moneyOnProvider)
            ? l10n.settingsSumMoneyOn
            : l10n.settingsSumMoneyOff;
      case SettingValueCategory.help:
        return reach.advanced
            ? l10n.settingsSumHelpAdvanced
            : l10n.settingsSumHelp;
    }
  }
}

/// The search field at the top of Profile (FR-SET-08). Tapping it opens the
/// full-screen search with the keyboard up.
class SettingsSearchField extends StatelessWidget {
  const SettingsSearchField({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      button: true,
      label: l10n.settingsSearch,
      excludeSemantics: true,
      child: GlassCard(
        padding: EdgeInsets.zero,
        child: InkWell(
          key: const ValueKey('settingsSearchField'),
          borderRadius: BorderRadius.circular(TokenRadius.card),
          onTap: () => context.push(AppRoutes.settingsSearch),
          child: Padding(
            padding: const EdgeInsets.symmetric(
              horizontal: TokenSpace.s16,
              vertical: TokenSpace.s12,
            ),
            child: Row(
              children: [
                const Icon(
                  LucideIcons.search,
                  size: 20,
                  color: TokenColors.textMuted,
                ),
                const SizedBox(width: TokenSpace.s12),
                Text(
                  l10n.settingsSearch,
                  style: TokenText.body.copyWith(color: TokenColors.textMuted),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
