import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../core/device_store.dart';
import '../../core/view_cache.dart';
import '../coach/section_drafts.dart';
import '../log/log_queue.dart';
import '../train/live_session.dart';

/// What the phone keeps for the signed-in account, and forgetting it, so
/// nothing of one account is ever shown to, or sent as, another (FR-ACC-02).
/// The phone notes which account its data belongs to.
///
/// Three kinds of thing are kept on the phone:
/// * [deviceLevel]: about the phone itself, such as the tour having been
///   seen. Kept whoever signs in.
/// * [accountBound]: work done on the phone that hasn't reached the server
///   yet (logs and sets made offline), and choices made on this phone for
///   the account, such as reading Health Connect. Kept while nobody is signed
///   in, so the same account picks them up again, and forgotten as soon as a
///   different account signs in. Never sent as anyone else.
/// * Everything else is a copy of what the account's screens showed. It is
///   forgotten on every sign-out.
///
/// A key added to [DeviceKeys.all] is a copy unless it's listed here, so it
/// is forgotten by default.
class AccountData {
  AccountData(this._ref);

  final Ref _ref;

  /// About the phone, not the account: kept whoever signs in.
  static const deviceLevel = {
    DeviceKeys.account,
    DeviceKeys.installStarted,
    DeviceKeys.updateNeededBelow,
    DeviceKeys.updateDismissed,
    DeviceKeys.tourSeen,
    DeviceKeys.notificationsAsked,
    DeviceKeys.restVibrate,
    DeviceKeys.restBuzz,
    DeviceKeys.watchBuzzOnWatch,
    DeviceKeys.watchHeartRate,
    DeviceKeys.watchAskEffort,
    DeviceKeys.watchKeepScreenOn,
    DeviceKeys.somethingOffTab,
    DeviceKeys.somethingOffTabAt,
    // What's scheduled on the phone, so it can be cancelled: the app starting
    // afresh signed out cancels it all with this.
    DeviceKeys.reminderPlan,
  };

  /// Work still to send, and this phone's choices for the account: kept for
  /// the same account across a sign-out, forgotten when another signs in.
  static const accountBound = {
    DeviceKeys.logQueue,
    DeviceKeys.trainingSession,
    DeviceKeys.trainingOutbox,
    DeviceKeys.trainingPlans,
    DeviceKeys.trainingFinished,
    DeviceKeys.trainingNoticeDone,
    DeviceKeys.healthConnectConnected,
    DeviceKeys.hcBackgroundWarningOff,
    DeviceKeys.dailyTotalsVersion,
    DeviceKeys.healthWriteSessions,
    DeviceKeys.healthWrittenSessions,
    DeviceKeys.healthKitSleep,
    DeviceKeys.advancedTools,
    DeviceKeys.gettingStarted,
    DeviceKeys.gettingStartedLogged,
    DeviceKeys.addWhatYouDoHidden,
    DeviceKeys.milestoneMoments,
    DeviceKeys.settingsSearchRecent,
  };

  /// Copies of what the account's screens showed: forgotten on signing out.
  static Set<String> get copies =>
      DeviceKeys.all.difference(deviceLevel).difference(accountBound);

  SharedPreferencesWithCache get _store => _ref.read(deviceStoreProvider);

  /// The account the phone's data belongs to, if it's known.
  String? get owner => _store.getString(DeviceKeys.account);

  /// Forgets every copy of the account's screens: on signing out. Work still
  /// to send stays for the same account.
  Future<void> forgetCopies() async {
    for (final key in copies) {
      await _store.remove(key);
    }
    await _ref.read(viewCacheProvider).clear();
    await _ref.read(sectionDraftStoreProvider).clearAll();
  }

  /// Forgets everything of the account's, work still to send too.
  Future<void> forgetAll() async {
    await forgetCopies();
    for (final key in accountBound) {
      await _store.remove(key);
    }
    await _ref.read(queuedPhotoStoreProvider).clear();
    await _store.remove(DeviceKeys.account);
    // Anything that already read the queues starts again from nothing.
    _ref
      ..invalidate(logQueueProvider)
      ..invalidate(liveSessionProvider);
  }

  /// Makes the phone's data [account]'s, before its tokens are kept: if it
  /// belonged to another account, or to one the phone can't name, all of it
  /// is forgotten first, so nothing of theirs is shown or sent.
  Future<void> claimFor(String? account) async {
    if (account == null || owner != account) await forgetAll();
    if (account != null) await _store.setString(DeviceKeys.account, account);
  }

  /// Notes [account] as the owner if the phone doesn't know one yet: for a
  /// phone that was signed in before it kept track.
  Future<void> noteIfUnknown(String? account) async {
    if (account != null && owner == null) {
      await _store.setString(DeviceKeys.account, account);
    }
  }
}

final accountDataProvider = Provider<AccountData>(AccountData.new);

/// The account an access token was issued to: its `sub`. The token isn't
/// checked here (the server checks it on every call); this only tells whose
/// data the phone holds. Null if it can't be read.
String? accountOf(String? accessToken) {
  final parts = accessToken?.split('.');
  if (parts == null || parts.length != 3) return null;
  try {
    final payload = jsonDecode(
      utf8.decode(base64Url.decode(base64Url.normalize(parts[1]))),
    );
    final subject = payload is Map ? payload['sub'] : null;
    return subject is String && subject.isNotEmpty ? subject : null;
  } on FormatException {
    return null;
  }
}
