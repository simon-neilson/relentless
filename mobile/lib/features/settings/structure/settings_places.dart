import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../api/generated/relentless_api.dart';
import '../../../l10n/app_localizations.dart';
import '../../../routing/app_routes.dart';
import '../../auth/demo_account.dart';
import '../../key/key_unlock.dart';
import '../../lock/app_lock_settings.dart';
import '../../money/money_data.dart';
import '../../privacy/profile_data_set.dart';
import '../../sharing/sharing_data.dart';
import '../../train/watch_link.dart';
import '../../health_connect/device_hub.dart';
import '../advanced_tools.dart';
import '../own_ai/own_ai.dart';
import 'setting_anchor.dart';

typedef Words = String Function(AppLocalizations l10n);

/// What decides which categories and places show, and which can be reached
/// now (FR-SET-08, FR-SET-10). Choices the person can change (advanced
/// tools, app lock, a watch) leave a place findable but greyed; the device,
/// a demo account (FR-ACC-12) or what the server offers hide it.
@immutable
class SettingsReach {
  const SettingsReach({
    this.advanced = false,
    this.demo = false,
    this.moneyOffered = false,
    this.ownAiOffered = false,
    this.keyShown = false,
    this.watchShown = false,
    this.appLockOn = false,
    this.sharingOffered = false,
    this.healthConnect = true,
    this.appleHealth = false,
  });

  /// Reads them, watching each so the screen follows a change.
  factory SettingsReach.watch(WidgetRef ref) {
    final demo = ref.watch(demoAccountProvider);
    final key = ref.watch(keyStatusProvider).value;
    return SettingsReach(
      advanced: ref.watch(advancedToolsProvider),
      demo: demo,
      moneyOffered: ref.watch(moneyOfferedProvider),
      ownAiOffered: ref.watch(ownAiOfferedProvider),
      // Your key shows once Private is offered, or the account is Private
      // (SPEC §4.23).
      keyShown:
          !demo &&
          key != null &&
          (key.privateOffered == true ||
              key.custody == KeyStatusResponseCustody.private),
      // Shows whenever the watch link is on, watch or no watch, so the
      // install steps are there to find (FR-WATCH-11, FR-WATCH-12).
      watchShown: ref.watch(watchEnabledProvider),
      appLockOn: ref.watch(appLockSettingsProvider).enabled,
      // While the server offers sharing with a manager (FR-SHR-04); a demo
      // account can't share (FR-SHR-12).
      sharingOffered: !demo && ref.watch(sharingProvider).value != null,
      healthConnect: ref.watch(deviceHubProvider) == DeviceHub.healthConnect,
      appleHealth: ref.watch(deviceHubProvider) == DeviceHub.appleHealth,
    );
  }

  final bool advanced;
  final bool demo;
  final bool moneyOffered;
  final bool ownAiOffered;
  final bool keyShown;
  final bool watchShown;
  final bool appLockOn;
  final bool sharingOffered;

  /// The phone syncs with Health Connect: an Android phone, not an iPhone.
  final bool healthConnect;

  /// The phone syncs with Apple Health: an iPhone with `ios.preview` on.
  final bool appleHealth;
}

/// One category of settings at the top level (FR-SET-10). The list is data:
/// a test fails if more than eight could show.
@immutable
class SettingsCategoryDef {
  const SettingsCategoryDef(this.id, this.icon, this.title, {this.shown});

  final SettingValueCategory id;
  final IconData icon;
  final Words title;

  /// Whether it shows; null means always.
  final bool Function(SettingsReach reach)? shown;

  bool shownFor(SettingsReach reach) => shown?.call(reach) ?? true;

  String route({String? at}) => AppRoutes.settingsCategory(id.name, at: at);
}

/// The top level, in order (FR-SET-10).
final settingsCategories = <SettingsCategoryDef>[
  SettingsCategoryDef(
    SettingValueCategory.details,
    LucideIcons.userRound,
    (l) => l.settingsCatDetails,
  ),
  SettingsCategoryDef(
    SettingValueCategory.coach,
    LucideIcons.sparkles,
    (l) => l.settingsCatCoach,
  ),
  SettingsCategoryDef(
    SettingValueCategory.notifications,
    LucideIcons.bell,
    (l) => l.settingsCatNotifications,
  ),
  SettingsCategoryDef(
    SettingValueCategory.training,
    LucideIcons.dumbbell,
    (l) => l.settingsCatTraining,
  ),
  SettingsCategoryDef(
    SettingValueCategory.devices,
    LucideIcons.watch,
    (l) => l.settingsCatDevices,
  ),
  SettingsCategoryDef(
    SettingValueCategory.privacy,
    LucideIcons.shieldCheck,
    (l) => l.settingsCatPrivacy,
  ),
  SettingsCategoryDef(
    SettingValueCategory.money,
    LucideIcons.wallet,
    (l) => l.settingsCatMoney,
    shown: (r) => r.moneyOffered,
  ),
  SettingsCategoryDef(
    SettingValueCategory.help,
    LucideIcons.lifeBuoy,
    (l) => l.settingsCatHelp,
  ),
];

SettingsCategoryDef categoryDef(SettingValueCategory id) =>
    settingsCategories.firstWhere((c) => c.id == id);

/// What a place needs before it can be reached, when the person can change
/// it.
enum PlaceNeed { none, advanced, appLock, watch }

/// A screen, control or action under Profile that isn't a server setting,
/// or a server setting's control (its `home`): the phone's declarative list
/// for search (FR-SET-08). Every anchor here must be on its screen, and
/// every screen under Profile must have an entry: tests check both.
@immutable
class SettingPlace {
  const SettingPlace(
    this.anchor,
    this.category,
    this.icon,
    this.name,
    this.also, {
    this.route,
    this.section,
    this.description,
    this.need = PlaceNeed.none,
    this.hidden,
  });

  /// The control's anchor on its screen, and the entry's id.
  final String anchor;
  final SettingValueCategory category;
  final IconData icon;
  final Words name;

  /// Words it's also called, comma-separated in the string file.
  final Words also;

  /// The screen it's on, or null for its category's page.
  final String? route;

  /// The screen within the category, for "Apps & devices › Watch".
  final Words? section;
  final Words? description;
  final PlaceNeed need;

  /// Hidden for the device, a demo account, a role or what the server
  /// offers; null means never.
  final bool Function(SettingsReach reach)? hidden;

  bool hiddenFor(SettingsReach reach) => hidden?.call(reach) ?? false;

  /// Where a search result for it lands.
  String get location => route == null
      ? categoryDef(category).route(at: anchor)
      : SettingAnchor.at(route!, anchor);
}

const _details = SettingValueCategory.details;
const _coach = SettingValueCategory.coach;
const _notifications = SettingValueCategory.notifications;
const _training = SettingValueCategory.training;
const _devices = SettingValueCategory.devices;
const _privacy = SettingValueCategory.privacy;
const _money = SettingValueCategory.money;
const _help = SettingValueCategory.help;

bool _demo(SettingsReach r) => r.demo;
bool _noHealthConnect(SettingsReach r) => r.demo || !r.healthConnect;
bool _noAppleHealth(SettingsReach r) => r.demo || !r.appleHealth;

/// The phone's places, by category.
final settingPlaces = <SettingPlace>[
  // Your details. Daily macro targets are server settings, found by their
  // `home`.
  SettingPlace(
    'defaultMacros',
    _details,
    LucideIcons.chartPie,
    (l) => l.defaultMacrosTitle,
    (l) => l.settingsAlsoDefaultMacros,
  ),
  SettingPlace(
    'details.name',
    _details,
    LucideIcons.userRound,
    (l) => l.settingsYourName,
    (l) => l.settingsAlsoName,
    route: AppRoutes.profileDetails,
    section: (l) => l.settingsDetailsRow,
  ),
  SettingPlace(
    'details.gymWeight',
    _details,
    LucideIcons.dumbbell,
    (l) => l.profileGymWeights,
    (l) => l.settingsAlsoGymWeight,
    route: AppRoutes.profileDetails,
    section: (l) => l.settingsDetailsRow,
    description: (l) => l.profileGymWeightsHint,
  ),
  SettingPlace(
    'details.bodyWeight',
    _details,
    LucideIcons.scale,
    (l) => l.profileBodyWeight,
    (l) => l.settingsAlsoBodyWeight,
    route: AppRoutes.profileDetails,
    section: (l) => l.settingsDetailsRow,
    description: (l) => l.profileBodyWeightHint,
  ),
  SettingPlace(
    'details.dob',
    _details,
    LucideIcons.cake,
    (l) => l.profileDateOfBirth,
    (l) => l.settingsAlsoDob,
    route: AppRoutes.profileDetails,
    section: (l) => l.settingsDetailsRow,
  ),
  SettingPlace(
    'details.sex',
    _details,
    LucideIcons.userRound,
    (l) => l.profileSex,
    (l) => l.settingsAlsoSex,
    route: AppRoutes.profileDetails,
    section: (l) => l.settingsDetailsRow,
    description: (l) => l.profileSexHelp,
  ),
  SettingPlace(
    'details.height',
    _details,
    LucideIcons.ruler,
    (l) => l.profileHeight,
    (l) => l.settingsAlsoHeight,
    route: AppRoutes.profileDetails,
    section: (l) => l.settingsDetailsRow,
  ),
  SettingPlace(
    'weekStart',
    _details,
    LucideIcons.calendarDays,
    (l) => l.settingsWeekStart,
    (l) => l.settingsAlsoWeekStart,
    description: (l) => l.settingsWeekStartBody,
  ),
  // Coach & AI.
  SettingPlace(
    'yourCoach',
    _coach,
    LucideIcons.sparkles,
    (l) => l.profileYourCoach,
    (l) => l.settingsAlsoYourCoach,
  ),
  SettingPlace(
    'ownAi',
    _coach,
    LucideIcons.cpu,
    (l) => l.ownAiTitle,
    (l) => l.settingsAlsoOwnAi,
    hidden: (r) => r.demo || !r.ownAiOffered,
  ),
  // Notifications. The coach's reminders are server settings: these give
  // their `home` a screen, and search lists the settings themselves.
  SettingPlace(
    'reminder.morning',
    _notifications,
    LucideIcons.sunrise,
    (l) => l.reminderMorning,
    (_) => '',
    description: (l) => l.reminderMorningBody,
  ),
  SettingPlace(
    'reminder.evening',
    _notifications,
    LucideIcons.moon,
    (l) => l.reminderEvening,
    (_) => '',
    description: (l) => l.reminderEveningBody,
  ),
  SettingPlace(
    'reminder.measurements',
    _notifications,
    LucideIcons.ruler,
    (l) => l.reminderMeasurements,
    (_) => '',
    description: (l) => l.reminderMeasurementsBody,
  ),
  SettingPlace(
    'reminder.unlogged',
    _notifications,
    LucideIcons.calendarX,
    (l) => l.reminderUnlogged,
    (_) => '',
    description: (l) => l.reminderUnloggedBody,
  ),
  SettingPlace(
    'reminder.lockScreen',
    _notifications,
    LucideIcons.eye,
    (l) => l.reminderLockScreenDetails,
    (_) => '',
    description: (l) => l.reminderLockScreenDetailsBody,
  ),
  SettingPlace(
    'reminders.own',
    _notifications,
    LucideIcons.bellPlus,
    (l) => l.reminderOwnTitle,
    (l) => l.settingsAlsoOwnReminders,
  ),
  SettingPlace(
    'reminders.quiet',
    _notifications,
    LucideIcons.bellOff,
    (l) => l.reminderQuietTitle,
    (l) => l.settingsAlsoQuietHours,
  ),
  // Sessions & training.
  SettingPlace(
    'menu',
    _training,
    LucideIcons.panelBottom,
    (l) => l.menuSettingsTitle,
    (l) => l.settingsAlsoMenu,
    description: (l) => l.menuSettingsSubtitle,
  ),
  SettingPlace(
    'goalsLayout',
    _training,
    LucideIcons.layoutDashboard,
    (l) => l.menuGoalsLayout,
    (l) => l.settingsAlsoGoalsLayout,
    route: AppRoutes.settingsMenu,
    section: (l) => l.menuSettingsTitle,
  ),
  SettingPlace(
    'sessionKinds',
    _training,
    LucideIcons.shapes,
    (l) => l.settingsSessionKinds,
    (l) => l.settingsAlsoSessionKinds,
    description: (l) => l.settingsSessionKindsBody,
  ),
  SettingPlace(
    'restVibrate',
    _training,
    LucideIcons.vibrate,
    (l) => l.settingsRestVibrate,
    (l) => l.settingsAlsoRestVibrate,
    description: (l) => l.settingsRestVibrateBody,
  ),
  SettingPlace(
    'restBuzz',
    _training,
    LucideIcons.audioWaveform,
    (l) => l.settingsRestBuzz,
    (l) => l.settingsAlsoRestBuzz,
  ),
  // Apps & devices.
  SettingPlace(
    'healthConnect',
    _devices,
    LucideIcons.heartPulse,
    (l) => l.settingsHealthConnect,
    (l) => l.settingsAlsoHealthConnect,
    hidden: _noHealthConnect,
  ),
  SettingPlace(
    'appleHealth',
    _devices,
    LucideIcons.heartPulse,
    (l) => l.syncTitleApple,
    (l) => l.settingsAlsoAppleHealth,
    hidden: _noAppleHealth,
  ),
  SettingPlace(
    'sources',
    _devices,
    LucideIcons.plug,
    (l) => l.settingsSources,
    (l) => l.settingsAlsoSources,
    description: (l) => l.settingsSourcesSubtitle,
    hidden: _demo,
  ),
  SettingPlace(
    'calendarFeeds',
    _devices,
    LucideIcons.calendarRange,
    (l) => l.calendarFeedsTitle,
    (l) => l.settingsAlsoCalendarFeeds,
    hidden: _demo,
  ),
  SettingPlace(
    'watch',
    _devices,
    LucideIcons.watch,
    (l) => l.settingsWatch,
    (l) => l.settingsAlsoWatch,
    description: (l) => l.settingsWatchSubtitle,
    need: PlaceNeed.watch,
  ),
  // Privacy & security. App lock and Lock after are server settings,
  // found by their `home`.
  SettingPlace(
    'appLock',
    _privacy,
    LucideIcons.fingerprint,
    (l) => l.settingsAppLock,
    (l) => l.settingsAlsoAppLock,
    description: (l) => l.settingsAppLockBody,
  ),
  SettingPlace(
    'lockAfter',
    _privacy,
    LucideIcons.timer,
    (l) => l.settingsLockAfter,
    (l) => l.settingsAlsoLockAfter,
    need: PlaceNeed.appLock,
  ),
  SettingPlace(
    'yourKey',
    _privacy,
    LucideIcons.keyRound,
    (l) => l.keyTitle,
    (l) => l.settingsAlsoYourKey,
    hidden: (r) => !r.keyShown,
  ),
  SettingPlace(
    'sharing',
    _privacy,
    LucideIcons.users,
    (l) => l.sharingTitle,
    (l) => l.settingsAlsoSharing,
    hidden: (r) => !r.sharingOffered,
  ),
  SettingPlace(
    'signInMethods',
    _privacy,
    LucideIcons.keyRound,
    (l) => l.signInMethodsTitle,
    (l) => l.settingsAlsoSignInMethods,
    description: (l) => l.signInMethodsSubtitle,
    hidden: _demo,
  ),
  SettingPlace(
    'signedInDevices',
    _privacy,
    LucideIcons.monitorSmartphone,
    (l) => l.devicesTitle,
    (l) => l.settingsAlsoDevices,
    hidden: _demo,
  ),
  SettingPlace(
    'dataPrivacy',
    _privacy,
    LucideIcons.shieldCheck,
    (l) => l.profileDataPrivacy,
    (l) => l.settingsAlsoDataPrivacy,
  ),
  SettingPlace(
    'privacy.consents',
    _privacy,
    LucideIcons.fileCheck,
    (l) => l.privacyConsentsHeading,
    (l) => l.settingsAlsoConsents,
    route: AppRoutes.dataPrivacy,
    section: (l) => l.profileDataPrivacy,
  ),
  SettingPlace(
    'privacy.export',
    _privacy,
    LucideIcons.download,
    (l) => l.privacyExport,
    (l) => l.settingsAlsoExport,
    route: AppRoutes.dataPrivacy,
    section: (l) => l.profileDataPrivacy,
  ),
  SettingPlace(
    'privacy.delete',
    _privacy,
    LucideIcons.trash2,
    (l) => l.privacyDelete,
    (l) => l.settingsAlsoDelete,
    route: AppRoutes.dataPrivacy,
    section: (l) => l.profileDataPrivacy,
    hidden: _demo,
  ),
  // Money, when it's offered.
  SettingPlace(
    'money',
    _money,
    LucideIcons.wallet,
    (l) => l.moneyTitle,
    (l) => l.settingsAlsoMoney,
    hidden: (r) => !r.moneyOffered,
  ),
  // Help & advanced.
  SettingPlace(
    'connectionHealth',
    _help,
    LucideIcons.activity,
    (l) => l.healthTitle,
    (l) => l.settingsAlsoConnectionHealth,
  ),
  SettingPlace(
    'somethingOff',
    _help,
    LucideIcons.messageSquareWarning,
    (l) => l.somethingOffRow,
    (l) => l.settingsAlsoSomethingOff,
    description: (l) => l.somethingOffRowSubtitle,
  ),
  SettingPlace(
    'somethingOffTab',
    _help,
    LucideIcons.panelRight,
    (l) => l.somethingOffTabSetting,
    (l) => l.settingsAlsoSomethingOffTab,
  ),
  SettingPlace(
    'tour',
    _help,
    LucideIcons.map,
    (l) => l.settingsTour,
    (l) => l.settingsAlsoTour,
  ),
  SettingPlace(
    'appVersion',
    _help,
    LucideIcons.download,
    (l) => l.settingsAppVersion,
    (l) => l.settingsAlsoAppVersion,
  ),
  SettingPlace(
    'advancedTools',
    _help,
    LucideIcons.wrench,
    (l) => l.settingsAdvancedTools,
    (l) => l.settingsAlsoAdvancedTools,
    description: (l) => l.settingsAdvancedToolsBody,
  ),
  SettingPlace(
    'calculations',
    _help,
    LucideIcons.calculator,
    (l) => l.calcTitle,
    (l) => l.settingsAlsoCalculations,
    need: PlaceNeed.advanced,
  ),
  SettingPlace(
    'usage',
    _help,
    LucideIcons.chartColumn,
    (l) => l.profileUsage,
    (l) => l.settingsAlsoUsage,
    need: PlaceNeed.advanced,
  ),
  SettingPlace(
    'everySetting',
    _help,
    LucideIcons.slidersHorizontal,
    (l) => l.settingsEverySetting,
    (l) => l.settingsAlsoEverySetting,
    description: (l) => l.settingsEverySettingBody,
    need: PlaceNeed.advanced,
  ),
  SettingPlace(
    'hcProbe',
    _help,
    LucideIcons.heartPulse,
    (l) => l.profileHealthConnectProbe,
    (l) => l.settingsAlsoHcProbe,
    need: PlaceNeed.advanced,
    hidden: _noHealthConnect,
  ),
  SettingPlace(
    'help.testingTools',
    _help,
    LucideIcons.flaskConical,
    (l) => l.testingToolsHeading,
    (l) => l.settingsAlsoTestingTools,
    route: AppRoutes.dataPrivacy,
    section: (l) => l.profileDataPrivacy,
    need: PlaceNeed.advanced,
    // Only in builds that carry them.
    hidden: (r) => r.demo || !testingToolsEnabled,
  ),
];

/// Answers with no place, for things people look for that aren't there
/// (FR-SET-08): (id, icon, name, also-called, answer).
final settingAnswers = <(String, IconData, Words, Words, Words)>[
  (
    'answer.darkMode',
    LucideIcons.moon,
    (l) => l.settingsDarkMode,
    (l) => l.settingsAlsoDarkMode,
    (l) => l.settingsAnswerDarkMode,
  ),
];

/// The place with this anchor, or null.
SettingPlace? placeAt(String anchor) {
  for (final place in settingPlaces) {
    if (place.anchor == anchor) return place;
  }
  return null;
}

/// Splits a comma-separated also-called string.
List<String> alsoWords(String words) => [
  for (final w in words.split(','))
    if (w.trim().isNotEmpty) w.trim(),
];
