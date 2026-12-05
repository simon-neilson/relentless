import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Small, non-secret facts the app keeps on the phone, with their keys in one
/// place. Tokens are not here: they go in secure storage (`TokenStore`).
abstract final class DeviceKeys {
  /// The welcome tour was finished or skipped on this phone (FR-ACC-08).
  static const tourSeen = 'tour.seen';

  /// The signed-in user has every consent at its current version (FR-ACC-03).
  static const consentsComplete = 'consents.complete';

  /// The signed-in manager uses Relentless only for the people they look
  /// after (FR-SHR-01): no health setup of their own, and People first.
  static const managerOnly = 'manager.only';

  /// The Quick profile step is behind the signed-in user: saved, skipped, or
  /// already on the server (FR-ACC-04).
  static const profileSetupDone = 'profile.setupDone';

  /// Copies of the user's app-lock settings, so the lock works offline and
  /// before the API answers (FR-ACC-07).
  static const appLockEnabled = 'appLock.enabled';
  static const appLockTimeoutMinutes = 'appLock.timeoutMinutes';

  /// The training session under way, as last seen, and the changes to it
  /// still to reach the server, so a session keeps going offline (FR-TRN-15).
  static const trainingSession = 'training.session';
  static const trainingOutbox = 'training.outbox';

  /// Sets still to do in that session whose figures were changed by hand,
  /// kept as you move about it (FR-TRN-08).
  static const trainingPlans = 'training.plans';

  /// Done pressed on the session's notification while the app wasn't
  /// running, kept until the session opens again (FR-TRN-10).
  static const trainingNoticeDone = 'training.noticeDone';

  /// Your plates and warm-up ramp, as last fetched, so the plate calculator
  /// works offline (FR-TRN-20).
  static const trainingPlates = 'training.plates';

  /// The phone's link to the watch is on (`watch.enabled`, FR-WATCH-12),
  /// kept so it's right before the server answers.
  static const watchEnabled = 'watch.enabled';

  /// The watch's last operations, by id, with the phone's answer to each, so
  /// one sent again is answered the same and done once (SPEC §8.9). No
  /// figures.
  static const watchAnswered = 'watch.answered';

  /// Settings → Watch (FR-WATCH-11): about this phone and its watch, so
  /// they're kept here.
  static const watchBuzzOnWatch = 'watch.buzzOnWatch';
  static const watchHeartRate = 'watch.heartRate';
  static const watchAskEffort = 'watch.askEffort';
  static const watchKeepScreenOn = 'watch.keepScreenOn';

  /// The next session as last seen, and a preview of it with its suggested
  /// weights, so a session can start with no connection (FR-TRN-15).
  static const trainingNext = 'training.next';
  static const trainingPreview = 'training.preview';

  /// A copy of the user's reminder settings, as JSON (FR-NOT-01).
  static const reminderSettings = 'reminders.settings';

  /// The reminders scheduled on this phone and the timezone they were scheduled
  /// in, as JSON, so they can be scheduled again without the app or the API:
  /// after a timezone change, say.
  static const reminderPlan = 'reminders.plan';

  /// A copy of the user's own reminders and quiet hours, as the API gave
  /// them, so Settings opens with them offline (FR-NOT-03, FR-NOT-04).
  static const ownReminders = 'reminders.own';

  /// The app has asked for permission to show notifications once already.
  static const notificationsAsked = 'reminders.notificationsAsked';

  /// Health Connect was connected on this phone, so it syncs on opening and
  /// in the background (FR-DEV-01, FR-DEV-03).
  static const healthConnectConnected = 'healthConnect.connected';

  /// The user chose not to be warned that Health Connect can't read in the
  /// background (FR-SET-05). Forgotten once background reading is allowed.
  static const hcBackgroundWarningOff = 'healthConnect.backgroundWarningOff';

  /// Whether the phone vibrates when a rest ends, and the pattern it plays
  /// (FR-TRN-10).
  static const restVibrate = 'training.restVibrate';
  static const restBuzz = 'training.restBuzz';

  /// Logs made with no connection, waiting to be sent, as JSON (NFR-UX-06).
  static const logQueue = 'log.queue';

  /// Today's Log chat as last opened, so it still shows offline (NFR-UX-06).
  static const logChat = 'log.chat';

  /// The one-tap favourites as last seen, so they still work offline.
  static const favourites = 'log.favourites';

  /// Sessions finished with no connection, as the phone worked them out, by
  /// id, until the server has them (FR-TRN-15).
  static const trainingFinished = 'training.finished';

  /// Which of onboarding's last steps is next: `devices` or `coach`
  /// (SPEC §7.4). Absent once they're done.
  static const setupStep = 'onboarding.setupStep';

  /// The Getting started card shows on Today, and whether something has
  /// been logged since it started (app review, recommendation 10).
  static const gettingStarted = 'gettingStarted.shown';
  static const gettingStartedLogged = 'gettingStarted.logged';

  /// Settings → Advanced shows the owner's tools (app review,
  /// recommendation 6).
  static const advancedTools = 'settings.advancedTools';

  /// The version of the daily totals (steps, calories, distance, floors) this
  /// phone last sent for its whole history. Below
  /// [HealthSync.dailyTotalsVersion], the next full sync reads them all again.
  static const dailyTotalsVersion = 'healthConnect.dailyTotalsVersion';

  /// The Add what you do card on Today was hidden (FR-TRN-46).
  static const addWhatYouDoHidden = 'menu.addWhatYouDoHidden';

  /// The Goals layout is on (`ui.goalsLayout`, D51), kept so the bar is right
  /// before the server answers.
  static const goalsLayout = 'ui.goalsLayout';

  /// How a set's effort is entered (`training.effortScale`, FR-TRN-12): rpe
  /// or rir, kept so a session with no signal shows it right.
  static const effortScale = 'training.effortScale';

  /// The next set steps down after a short one (`training.autoAdjust`,
  /// SPEC §5.6), kept so the live session's menu shows it with no signal.
  static const autoAdjust = 'training.autoAdjust';

  /// The milestone moments that have played on this phone, and those
  /// closed, by goal id and milestone (FR-GOAL-20). No figures.
  static const milestoneMoments = 'goals.milestoneMoments';

  /// The signed-in account is a shared demo account (FR-ACC-12): the phone
  /// sends it nothing from Health Connect.
  static const demoAccount = 'account.demo';

  /// This phone writes finished sessions to Health Connect (FR-DEV-13).
  static const healthWriteSessions = 'healthConnect.writeSessions';

  /// The sessions written to Health Connect, by id, with a fingerprint of
  /// what was written: no figures.
  static const healthWrittenSessions = 'healthConnect.writtenSessions';

  /// Whether the Something's off tab shows on every screen, and where it
  /// sits on the screen's edge, as a fraction of the height (FR-ADM-16).
  static const somethingOffTab = 'problems.somethingOffTab';
  static const somethingOffTabAt = 'problems.somethingOffTabAt';

  /// The last few settings picked in Search settings, as ids only, never
  /// what was typed (FR-SET-08).
  static const settingsSearchRecent = 'settings.searchRecent';

  /// This install has started once, on iPhone (FR-IOS-09). iOS keeps
  /// Keychain items when an app is deleted, so the first start without this
  /// clears any left over, and a reinstall starts signed out.
  static const installStarted = 'install.started';

  /// Copy of `ios.preview`, the switch that shows the iPhone's half-built
  /// parts (DESIGN IPHONE.md §1), so it's right before the server answers.
  static const iosPreview = 'ios.preview';

  /// The ids and times of the sleep sessions sent from Apple Health in the
  /// last month, so a regrouped night can delete what's gone (IPHONE.md §3).
  static const healthKitSleep = 'healthKit.sleep';

  /// The account whose data the phone holds, by its id, so another account
  /// signing in never sees or sends it (`AccountData`).
  static const account = 'account.id';

  /// The update check (FR-UPD-04): the minimum build the server last gave,
  /// while this build is older, so the app stays stopped offline until it's
  /// updated. And the latest build whose Update strip was closed, with when
  /// it may show again (FR-UPD-03), as `<build>|<ISO time>`.
  static const updateNeededBelow = 'update.neededBelow';
  static const updateDismissed = 'update.dismissed';

  /// Where the last "what changed since" check got to (FR-SYNC-03): the
  /// server's change counter for the signed-in person.
  static const syncCursor = 'sync.cursor';

  static const all = {
    syncCursor,
    updateNeededBelow,
    updateDismissed,
    account,
    installStarted,
    iosPreview,
    healthKitSleep,
    settingsSearchRecent,
    somethingOffTab,
    somethingOffTabAt,
    healthWriteSessions,
    healthWrittenSessions,
    demoAccount,
    addWhatYouDoHidden,
    goalsLayout,
    effortScale,
    autoAdjust,
    milestoneMoments,
    advancedTools,
    dailyTotalsVersion,
    setupStep,
    gettingStarted,
    gettingStartedLogged,
    logQueue,
    logChat,
    favourites,
    trainingFinished,
    tourSeen,
    consentsComplete,
    managerOnly,
    profileSetupDone,
    appLockEnabled,
    appLockTimeoutMinutes,
    trainingSession,
    trainingOutbox,
    trainingPlans,
    trainingNoticeDone,
    trainingPlates,
    watchEnabled,
    watchAnswered,
    watchBuzzOnWatch,
    watchHeartRate,
    watchAskEffort,
    watchKeepScreenOn,
    trainingNext,
    trainingPreview,
    reminderSettings,
    reminderPlan,
    ownReminders,
    notificationsAsked,
    healthConnectConnected,
    hcBackgroundWarningOff,
    restVibrate,
    restBuzz,
  };
}

/// Loaded in `main()` before the app starts, then read synchronously.
final deviceStoreProvider = Provider<SharedPreferencesWithCache>(
  (ref) => throw UnimplementedError('Overridden in main()'),
);

Future<SharedPreferencesWithCache> openDeviceStore() =>
    SharedPreferencesWithCache.create(
      cacheOptions: const SharedPreferencesWithCacheOptions(
        allowList: DeviceKeys.all,
      ),
    );
