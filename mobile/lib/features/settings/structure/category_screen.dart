import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../api/api_problem.dart';
import '../../../api/api_providers.dart';
import '../../../api/generated/relentless_api.dart';
import '../../../l10n/app_localizations.dart';
import '../../../routing/app_routes.dart';
import '../../../theme/tokens.g.dart';
import '../../../ui/bottom_insets.dart';
import '../../../ui/glass_card.dart';
import '../../../ui/screen_background.dart';
import '../../../ui/section_label.dart';
import '../../coach/coverage.dart';
import '../../health_connect/sync/health_sync_controller.dart';
import '../../lock/app_lock_settings.dart';
import '../../lock/device_auth.dart';
import '../../privacy/profile_data_set.dart';
import '../../problems/something_off_sheet.dart';
import '../../problems/something_off_tab.dart';
import '../../profile/profile_setup.dart';
import '../../reminders/reminders_section.dart';
import '../../train/rest_buzz_section.dart';
import '../../update/app_version_row.dart';
import '../advanced_tools.dart';
import '../default_macros_sheet.dart';
import '../connection_health/connection_health.dart';
import '../connection_health/connection_health_screen.dart';
import '../money_settings_card.dart';
import '../own_ai/own_ai.dart';
import 'catalog_settings.dart';
import 'setting_anchor.dart';
import 'setting_sheet.dart';
import 'settings_index.dart';
import 'settings_places.dart';
import '../../health_connect/device_hub.dart';

/// Whether the phone can check a fingerprint, face or screen lock at all.
final canLockProvider = FutureProvider.autoDispose<bool>(
  (ref) => ref.watch(deviceAuthProvider).isAvailable(),
);

/// One category of settings (FR-SET-10): at most four labelled sections,
/// then More, the category's everyday server settings with no control of
/// their own (FR-SET-09). Opened with `?at=` it lands on a control
/// (FR-SET-08).
class SettingsCategoryScreen extends ConsumerWidget {
  const SettingsCategoryScreen({super.key, required this.category});

  final SettingValueCategory category;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final reach = SettingsReach.watch(ref);
    const gap = SizedBox(height: TokenSpace.s24);
    final sections = switch (category) {
      SettingValueCategory.details => [const _DetailsSection()],
      SettingValueCategory.coach => [_CoachSection(reach)],
      SettingValueCategory.notifications => [const RemindersSection()],
      SettingValueCategory.training => [
        const _TrainingSection(),
        gap,
        const RestBuzzSection(),
      ],
      SettingValueCategory.devices => [_DevicesSection(reach)],
      SettingValueCategory.privacy => [_PrivacySections(reach)],
      SettingValueCategory.money => [
        const SettingAnchor(id: 'money', child: MoneySettingsCard()),
      ],
      SettingValueCategory.help => [_HelpSections(reach)],
    };
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(categoryDef(category).title(l10n)),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: [
            ...sections,
            MoreSection(category: category),
          ],
        ),
      ),
    );
  }
}

/// A labelled card of rows.
class _Section extends StatelessWidget {
  const _Section(this.label, this.rows);

  final String label;
  final List<Widget> rows;

  @override
  Widget build(BuildContext context) => Column(
    crossAxisAlignment: CrossAxisAlignment.stretch,
    children: [
      SectionLabel(label),
      const SizedBox(height: TokenSpace.s8),
      GlassCard(
        padding: EdgeInsets.zero,
        child: Column(
          children: [
            for (final (index, row) in rows.indexed) ...[
              if (index > 0) const Divider(height: 1),
              row,
            ],
          ],
        ),
      ),
    ],
  );
}

/// A row that opens a screen, with its anchor.
class _LinkRow extends StatelessWidget {
  const _LinkRow({
    required this.anchor,
    required this.icon,
    required this.title,
    this.subtitle,
    required this.route,
  });

  final String anchor;
  final IconData icon;
  final String title;
  final String? subtitle;
  final String route;

  @override
  Widget build(BuildContext context) => SettingAnchor(
    id: anchor,
    child: ListTile(
      leading: Icon(icon),
      title: Text(title),
      subtitle: subtitle == null ? null : Text(subtitle!),
      trailing: const Icon(LucideIcons.chevronRight),
      onTap: () => context.push(route),
    ),
  );
}

/// The everyday settings of a category with no control of their own
/// (FR-SET-09), each with its value, opening the sheet built from its
/// definition. A new everyday setting shows here by itself.
class MoreSection extends ConsumerWidget {
  const MoreSection({super.key, required this.category});

  final SettingValueCategory category;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final all = ref.watch(catalogSettingsProvider).value;
    if (all == null) return const SizedBox.shrink();
    final more = moreSettings(all, category);
    if (more.isEmpty) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(top: TokenSpace.s24),
      child: _Section(l10n.settingsMore, [
        for (final setting in more) SettingRow(setting: setting),
      ]),
    );
  }
}

/// A server setting as a row: its title, its value, and the sheet.
class SettingRow extends StatelessWidget {
  const SettingRow({super.key, required this.setting});

  final SettingValue setting;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return SettingAnchor(
      id: moreAnchor(setting.key!),
      child: ListTile(
        title: Text(setting.title ?? setting.key!),
        trailing: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 140),
          child: Text(
            settingValueText(l10n, setting, setting.value),
            textAlign: TextAlign.end,
            overflow: TextOverflow.ellipsis,
            style: TokenText.bodyS.copyWith(color: TokenColors.accentLight),
          ),
        ),
        onTap: () => showSettingSheet(context, setting),
      ),
    );
  }
}

/// The name of a day of the week, Monday first.
String weekdayName(String locale, UpdateProfileRequestWeekStart day) =>
    DateFormat.EEEE(locale).format(
      // 1 January 2024 was a Monday.
      DateTime(2024, 1, 1 + UpdateProfileRequestWeekStart.values.indexOf(day)),
    );

UpdateProfileRequestWeekStart? _weekStartOf(ProfileResponse? profile) =>
    switch (profile?.weekStart?.value) {
      final value? =>
        UpdateProfileRequestWeekStart.values
            .where((d) => d.value == value)
            .firstOrNull,
      null => null,
    };

class _DetailsSection extends ConsumerWidget {
  const _DetailsSection();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final locale = Localizations.localeOf(context).toString();
    final profile = ref.watch(profileProvider).value;
    final weekStart = _weekStartOf(profile);
    return _Section(l10n.settingsCatDetails, [
      ListTile(
        leading: const Icon(LucideIcons.userRound),
        title: Text(l10n.settingsDetailsRow),
        subtitle: Text(l10n.settingsDetailsRowBody),
        trailing: const Icon(LucideIcons.chevronRight),
        onTap: () => context.push(AppRoutes.profileDetails),
      ),
      SettingAnchor(
        id: 'defaultMacros',
        child: Builder(
          builder: (context) {
            final all = ref.watch(catalogSettingsProvider).value;
            num share(String key) =>
                (all?.where((s) => s.key == key).firstOrNull?.value as num?) ??
                0;
            return ListTile(
              key: const ValueKey('defaultMacrosRow'),
              leading: const Icon(LucideIcons.chartPie),
              title: Text(l10n.defaultMacrosTitle),
              subtitle: all == null
                  ? null
                  : Text(
                      l10n.defaultMacrosRowBody(
                        (share(defaultMacroKeys[0]) * 100).round(),
                        (share(defaultMacroKeys[1]) * 100).round(),
                      ),
                    ),
              trailing: const Icon(LucideIcons.chevronRight),
              onTap: all == null
                  ? null
                  : () => showDefaultMacrosSheet(context, all),
            );
          },
        ),
      ),
      SettingAnchor(
        id: 'weekStart',
        child: ListTile(
          leading: const Icon(LucideIcons.calendarDays),
          title: Text(l10n.settingsWeekStart),
          subtitle: Text(l10n.settingsWeekStartBody),
          trailing: weekStart == null
              ? null
              : Text(
                  weekdayName(locale, weekStart),
                  style: TokenText.bodyS.copyWith(
                    color: TokenColors.accentLight,
                  ),
                ),
          onTap: () => _chooseWeekStart(context, ref, weekStart),
        ),
      ),
    ]);
  }

  Future<void> _chooseWeekStart(
    BuildContext context,
    WidgetRef ref,
    UpdateProfileRequestWeekStart? current,
  ) async {
    final l10n = AppLocalizations.of(context);
    final locale = Localizations.localeOf(context).toString();
    final messenger = ScaffoldMessenger.of(context);
    final chosen = await showAppSheet<UpdateProfileRequestWeekStart>(
      context: context,
      isScrollControlled: true,
      builder: (context) => SafeArea(
        child: ListView(
          shrinkWrap: true,
          children: [
            for (final day in UpdateProfileRequestWeekStart.values)
              ListTile(
                title: Text(weekdayName(locale, day)),
                selected: day == current,
                trailing: day == current
                    ? const Icon(
                        LucideIcons.check,
                        color: TokenColors.accentLight,
                      )
                    : null,
                onTap: () => Navigator.of(context).pop(day),
              ),
          ],
        ),
      ),
    );
    if (chosen == null || chosen == current) return;
    try {
      await ref
          .read(apiProvider)
          .me
          .patchMe(body: UpdateProfileRequest(weekStart: chosen));
      ref.invalidate(profileProvider);
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }
}

class _CoachSection extends ConsumerWidget {
  const _CoachSection(this.reach);

  final SettingsReach reach;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final coverage = ref.watch(overallCoverageProvider).value;
    return _Section(l10n.settingsCoachSection, [
      SettingAnchor(
        id: 'yourCoach',
        child: ListTile(
          leading: const Icon(LucideIcons.sparkles),
          title: Text(l10n.profileYourCoach),
          subtitle: coverage == null
              ? null
              : Padding(
                  padding: const EdgeInsets.only(top: TokenSpace.s4),
                  child: Row(
                    children: [
                      SizedBox(width: 56, child: CoverageBar(coverage)),
                      const SizedBox(width: TokenSpace.s8),
                      Flexible(child: Text(l10n.profileCoverage(coverage))),
                    ],
                  ),
                ),
          trailing: const Icon(LucideIcons.chevronRight),
          onTap: () async {
            await context.push(AppRoutes.yourCoach);
            // Coverage may have changed in Your coach.
            ref.invalidate(overallCoverageProvider);
          },
        ),
      ),
      if (!placeAt('ownAi')!.hiddenFor(reach))
        _LinkRow(
          anchor: 'ownAi',
          icon: LucideIcons.cpu,
          title: l10n.ownAiTitle,
          subtitle: switch (ref.watch(ownAiStatusProvider).value?.connection) {
            null => l10n.ownAiSettingsOff,
            final connection => l10n.ownAiSettingsOn(
              connection.providerLabel ?? '',
            ),
          },
          route: AppRoutes.ownAi,
        ),
      // What the coach's AI has cost against the monthly budget, beside the
      // budget itself. Also under Advanced, for the owner's tools.
      _LinkRow(
        anchor: 'aiUsage',
        icon: LucideIcons.chartColumn,
        title: l10n.settingsAiUsage,
        subtitle: l10n.settingsAiUsageBody,
        route: AppRoutes.usage,
      ),
    ]);
  }
}

class _TrainingSection extends StatelessWidget {
  const _TrainingSection();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return _Section(l10n.menuSettingsTitle, [
      _LinkRow(
        anchor: 'menu',
        icon: LucideIcons.panelBottom,
        title: l10n.menuSettingsTitle,
        subtitle: l10n.menuSettingsSubtitle,
        route: AppRoutes.settingsMenu,
      ),
      _LinkRow(
        anchor: 'sessionKinds',
        icon: LucideIcons.shapes,
        title: l10n.settingsSessionKinds,
        subtitle: l10n.settingsSessionKindsBody,
        route: AppRoutes.trainKinds,
      ),
    ]);
  }
}

class _DevicesSection extends ConsumerWidget {
  const _DevicesSection(this.reach);

  final SettingsReach reach;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // A demo account can't connect anything real (FR-ACC-12).
    final rows = [
      if (!reach.demo) ...[
        // Only on a phone with a health hub: an iPhone has one only with
        // `ios.preview` on.
        if (ref.watch(deviceHubProvider) == DeviceHub.healthConnect)
          _LinkRow(
            anchor: 'healthConnect',
            icon: LucideIcons.heartPulse,
            title: l10n.settingsHealthConnect,
            subtitle: ref.watch(healthSyncProvider).connected
                ? l10n.settingsHealthConnectOn
                : l10n.settingsHealthConnectOff,
            route: AppRoutes.healthConnect,
          ),
        if (ref.watch(deviceHubProvider) == DeviceHub.appleHealth)
          _LinkRow(
            anchor: 'appleHealth',
            icon: LucideIcons.heartPulse,
            title: l10n.syncTitleApple,
            subtitle: ref.watch(healthSyncProvider).connected
                ? l10n.settingsHealthConnectOn
                : l10n.settingsHealthConnectOff,
            route: AppRoutes.healthConnect,
          ),
        _LinkRow(
          anchor: 'sources',
          icon: LucideIcons.plug,
          title: l10n.settingsSources,
          subtitle: l10n.settingsSourcesSubtitle,
          route: AppRoutes.sources,
        ),
        _LinkRow(
          anchor: 'calendarFeeds',
          icon: LucideIcons.calendarRange,
          title: l10n.calendarFeedsTitle,
          subtitle: l10n.settingsCalendarFeedsBody,
          route: AppRoutes.calendarFeeds,
        ),
      ],
      // Shows whenever the watch link is on, so the install steps and the
      // reason nothing is connected are always there to find (FR-WATCH-11).
      if (reach.watchShown)
        _LinkRow(
          anchor: 'watch',
          icon: LucideIcons.watch,
          title: l10n.settingsWatch,
          subtitle: l10n.settingsWatchSubtitle,
          route: AppRoutes.watchSettings,
        ),
    ];
    if (rows.isEmpty) return const SizedBox.shrink();
    return _Section(l10n.settingsDeviceData, rows);
  }
}

class _PrivacySections extends ConsumerWidget {
  const _PrivacySections(this.reach);

  final SettingsReach reach;

  /// The choices for the lock timeout, in minutes, within the setting's 0–60.
  static const _lockAfterChoices = [0, 1, 5, 15, 30, 60];

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final lock = ref.watch(appLockSettingsProvider);
    final canLock = ref.watch(canLockProvider).value ?? true;
    const gap = SizedBox(height: TokenSpace.s24);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _Section(l10n.settingsSecurity, [
          SettingAnchor(
            id: 'appLock',
            child: SwitchListTile(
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
          ),
          if (lock.enabled && canLock)
            SettingAnchor(
              id: 'lockAfter',
              child: ListTile(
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
            ),
          if (reach.keyShown)
            _LinkRow(
              anchor: 'yourKey',
              icon: LucideIcons.keyRound,
              title: l10n.keyTitle,
              subtitle: l10n.keySettingsSubtitle,
              route: AppRoutes.yourKey,
            ),
        ]),
        gap,
        _Section(l10n.privacyYourDataHeading, [
          _LinkRow(
            anchor: 'dataPrivacy',
            icon: LucideIcons.shieldCheck,
            title: l10n.profileDataPrivacy,
            subtitle: l10n.settingsDataPrivacyBody,
            route: AppRoutes.dataPrivacy,
          ),
          if (reach.sharingOffered)
            _LinkRow(
              anchor: 'sharing',
              icon: LucideIcons.users,
              title: l10n.sharingTitle,
              subtitle: l10n.settingsSharingBody,
              route: AppRoutes.sharing,
            ),
        ]),
        // A demo account can't sign others out (FR-ACC-12).
        if (!reach.demo) ...[
          gap,
          _Section(l10n.settingsAccount, [
            _LinkRow(
              anchor: 'signInMethods',
              icon: LucideIcons.keyRound,
              title: l10n.signInMethodsTitle,
              subtitle: l10n.signInMethodsSubtitle,
              route: AppRoutes.signInMethods,
            ),
            _LinkRow(
              anchor: 'signedInDevices',
              icon: LucideIcons.monitorSmartphone,
              title: l10n.devicesTitle,
              subtitle: l10n.devicesSettingsSubtitle,
              route: AppRoutes.signedInDevices,
            ),
          ]),
        ],
      ],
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

class _HelpSections extends ConsumerWidget {
  const _HelpSections(this.reach);

  final SettingsReach reach;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final advanced = reach.advanced;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _Section(l10n.settingsHelpSection, [
          _LinkRow(
            anchor: 'connectionHealth',
            icon: LucideIcons.activity,
            title: l10n.healthTitle,
            subtitle: _healthSubtitle(l10n, ref),
            route: AppRoutes.connectionHealth,
          ),
          // Here as well as the tab on every screen, which can be turned
          // off (FR-ADM-16).
          SettingAnchor(
            id: 'somethingOff',
            child: ListTile(
              leading: const Icon(LucideIcons.messageSquareWarning),
              title: Text(l10n.somethingOffRow),
              subtitle: Text(l10n.somethingOffRowSubtitle),
              onTap: () => showSomethingOff(context),
            ),
          ),
          SettingAnchor(
            id: 'somethingOffTab',
            child: SwitchListTile(
              secondary: const Icon(LucideIcons.panelRight),
              title: Text(l10n.somethingOffTabSetting),
              subtitle: Text(l10n.somethingOffTabSettingSubtitle),
              value: ref.watch(somethingOffTabShownProvider),
              onChanged: (shown) => unawaited(
                ref.read(somethingOffTabShownProvider.notifier).set(shown),
              ),
            ),
          ),
          // This build and whether it's up to date (FR-UPD-05).
          const AppVersionRow(),
          SettingAnchor(
            id: 'tour',
            child: ListTile(
              leading: const Icon(LucideIcons.map),
              title: Text(l10n.settingsTour),
              onTap: () => context.push(AppRoutes.tour),
            ),
          ),
        ]),
        const SizedBox(height: TokenSpace.s24),
        // The owner's tools (FR-SET-06), off by default.
        _Section(l10n.settingsAdvanced, [
          SettingAnchor(
            id: 'advancedTools',
            child: SwitchListTile(
              value: advanced,
              onChanged: ref.read(advancedToolsProvider.notifier).set,
              secondary: const Icon(LucideIcons.wrench),
              title: Text(l10n.settingsAdvancedTools),
              subtitle: Text(l10n.settingsAdvancedToolsBody),
            ),
          ),
          if (advanced) ...[
            _LinkRow(
              anchor: 'calculations',
              icon: LucideIcons.calculator,
              title: l10n.calcTitle,
              subtitle: l10n.calcSettingsSubtitle,
              route: AppRoutes.calculations,
            ),
            _LinkRow(
              anchor: 'usage',
              icon: LucideIcons.chartColumn,
              title: l10n.profileUsage,
              route: AppRoutes.usage,
            ),
            _LinkRow(
              anchor: 'everySetting',
              icon: LucideIcons.slidersHorizontal,
              title: l10n.settingsEverySetting,
              subtitle: l10n.settingsEverySettingBody,
              route: AppRoutes.everySetting,
            ),
            if (!reach.demo &&
                ref.watch(deviceHubProvider) == DeviceHub.healthConnect)
              _LinkRow(
                anchor: 'hcProbe',
                icon: LucideIcons.heartPulse,
                title: l10n.profileHealthConnectProbe,
                route: AppRoutes.healthConnectProbe,
              ),
            if (ref.watch(testingToolsProvider) && !reach.demo)
              _LinkRow(
                anchor: 'testingTools',
                icon: LucideIcons.flaskConical,
                title: l10n.testingToolsHeading,
                subtitle: l10n.settingsTestingToolsBody,
                route: placeAt('help.testingTools')!.location,
              ),
          ],
        ]),
      ],
    );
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
}
