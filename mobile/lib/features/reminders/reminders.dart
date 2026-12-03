import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/clock.dart';
import '../../core/device_store.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_router.dart';
import '../auth/session.dart';
import '../consent/consents_complete.dart';
import '../lock/app_lock.dart';
import '../log/day_data.dart';
import '../log/log_date.dart';
import '../today/goals_data.dart';
import '../profile/profile_setup.dart';
import 'notification_gateway.dart';
import 'own_reminders.dart';
import 'reminder_facts.dart';
import 'reminder_scheduler.dart';
import 'reminder_plan.dart';
import 'reminder_settings.dart';
import 'reminder_spec.dart';

/// Whether Android will show reminders, and how punctually.
@immutable
class ReminderPermissions {
  const ReminderPermissions({
    required this.notifications,
    required this.exactAlarms,
  });

  /// Whether the app may show notifications at all. On Android 13 and later
  /// the user has to say yes first.
  final bool notifications;

  /// Whether reminders arrive at the minute. From Android 14 that needs
  /// "Alarms & reminders" allowed for the app; without it they can be a few
  /// minutes late.
  final bool exactAlarms;
}

/// Checked again whenever the app comes back, since both are changed in
/// Android's own settings.
final reminderPermissionsProvider =
    FutureProvider.autoDispose<ReminderPermissions>((ref) async {
      final gateway = ref.watch(notificationGatewayProvider);
      // Read, not watched: [Reminders] invalidates this provider, so it can't
      // also depend on it.
      await ref.read(remindersProvider).ready;
      return ReminderPermissions(
        notifications: await gateway.notificationsAllowed(),
        exactAlarms: await gateway.exactAlarmsAllowed(),
      );
    });

/// The words reminders use. They're written outside any screen, so they can't
/// come from a BuildContext.
final reminderStringsProvider = Provider<AppLocalizations>(
  (ref) => lookupAppLocalizations(AppLocalizations.supportedLocales.first),
);

/// Whether this phone should have reminders at all: someone is signed in and
/// through onboarding.
final _remindersActiveProvider = Provider<bool>(
  (ref) =>
      ref.watch(sessionProvider) == SessionStatus.signedIn &&
      ref.watch(consentsCompleteProvider) &&
      ref.watch(profileSetupDoneProvider),
);

/// Keeps the phone's reminders in step with the user's settings (FR-NOT-01).
///
/// The app watches this, which keeps its listeners live. Start-up calls
/// [Reminders.refresh] once the session is restored. From then on it follows
/// signing in and out, changes to the settings, and the app coming back to the
/// front, when the timezone or a permission may have changed, and the
/// measurement and unlogged-day reminders may need working out again.
final remindersProvider = Provider<Reminders>((ref) {
  final reminders = Reminders(ref);
  ref.onDispose(reminders.dispose);
  return reminders;
});

class Reminders {
  Reminders(this._ref) {
    ready = _gateway.initialize(onOpened: _opened).catchError((Object _) {});
    _ref
      ..listen(_remindersActiveProvider, (_, _) {
        if (_started) refresh().ignore();
      })
      ..listen(reminderSettingsProvider, (_, _) => _reapply().ignore())
      ..listen(ownRemindersProvider, (_, _) => _ownChanged().ignore())
      ..listen(entriesChangedProvider, (_, _) => entriesChanged().ignore())
      // A habit ticked on Today skips its reminder for the rest of the day.
      ..listen(goalsChangedProvider, (_, _) => entriesChanged().ignore());
    _lifecycle = AppLifecycleListener(onResume: _resumed);
  }

  final Ref _ref;
  late final AppLifecycleListener _lifecycle;

  /// Completes when the notifications plugin is set up.
  late final Future<void> ready;

  /// One change at a time, so two can't interleave their cancels and schedules.
  Future<void> _queue = Future.value();

  /// Set by start-up's [refresh]. Until then the session isn't restored, so
  /// "signed out" doesn't yet mean anyone signed out.
  bool _started = false;

  /// What this run of the app last scheduled, to skip a change that isn't one.
  (List<ReminderSpec>, List<QuietSpan>)? _applied;

  /// What the measurement and unlogged-day reminders were last worked out
  /// from, and when. Null until the API has answered in this run of the app.
  ReminderFacts? _facts;
  DateTime? _factsAt;

  /// How long [_facts] are good for when the app comes back to the front.
  static const factsFresh = Duration(minutes: 30);

  NotificationGateway get _gateway => _ref.read(notificationGatewayProvider);
  ReminderScheduler get _scheduler => _ref.read(reminderSchedulerProvider);
  bool get _active => _ref.read(_remindersActiveProvider);

  void dispose() => _lifecycle.dispose();

  /// Fetches the settings and schedules what they ask for, or cancels
  /// everything if nobody is signed in. Offline, the phone's copy of the
  /// settings is used.
  Future<void> refresh() {
    _started = true;
    return _enqueue(_refresh);
  }

  Future<void> _refresh() async {
    if (!_active) {
      await ready;
      await _scheduler.clear();
      _applied = (const [], const []);
      return;
    }
    try {
      await _ref.read(reminderSettingsProvider.notifier).sync();
    } on Object {
      // Offline. What's on the phone will do.
    }
    await _loadFacts();
    await _apply();
    await _askOnce();
  }

  /// Works the measurement and unlogged-day reminders out again, after
  /// entries have been logged, changed or deleted: a measurement logged today
  /// moves that reminder to tomorrow, and a back-filled day stops the
  /// unlogged-day prompt. It runs whenever [entriesChangedProvider] counts a
  /// change, which a log, an undo, a revert and a committed back-fill all do.
  /// The user's own reminders are fetched again too: a habit ticked or a
  /// session finished skips today's, and one made by asking in Log is new.
  Future<void> entriesChanged() => _enqueue(() async {
    if (!_active) return;
    await _loadFacts();
    await _apply();
  });

  /// Where the reminder that started the app wants to go, if one did.
  Future<String?> launchRoute() async {
    await ready;
    try {
      return reminderRoute(await _gateway.launchPayload());
    } on Object {
      return null;
    }
  }

  /// Asks Android for the notification permission. Returns whether reminders
  /// can now be shown.
  Future<bool> requestNotifications() async {
    await ready;
    await _ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.notificationsAsked, true);
    final allowed = await _gateway.requestNotifications();
    _ref.invalidate(reminderPermissionsProvider);
    return allowed;
  }

  Future<void> _reapply() => _enqueue(() async {
    if (!_active) return;
    // A reminder just switched on may need facts the last load skipped.
    await _loadFacts();
    await _apply();
  });

  /// The user's own reminders or quiet hours changed, in Settings or by a
  /// fetch: they're already loaded, so just scheduled again.
  Future<void> _ownChanged() => _enqueue(() async {
    if (!_active) return;
    await _apply();
  });

  /// Leaves [_facts] as they were if the API can't be reached.
  Future<void> _loadFacts() async {
    final now = _ref.read(clockProvider)();
    try {
      await _ref.read(ownRemindersProvider.notifier).sync();
    } on Object {
      // Offline: the phone's copy will do.
    }
    try {
      _facts = await _ref
          .read(reminderFactsSourceProvider)
          .load(_ref.read(reminderSettingsProvider), now);
      _factsAt = now;
    } on Object {
      // Offline: keep what there was.
    }
  }

  bool get _factsStale {
    final at = _factsAt;
    if (at == null) return true;
    final now = _ref.read(clockProvider)();
    return now.difference(at) >= factsFresh ||
        (now.year, now.month, now.day) != (at.year, at.month, at.day);
  }

  Future<void> _apply() async {
    final settings = _ref.read(reminderSettingsProvider);
    final own = _ref.read(ownRemindersProvider);
    final l10n = _ref.read(reminderStringsProvider);
    final facts = _facts;
    final specs = buildReminderSpecs(
      settings,
      l10n,
      facts: facts,
      own: own,
      today: isoDate(todayBy(_ref.read(clockProvider))),
    );
    if (facts == null) {
      // Never heard from the API in this run: keep the measurement and
      // unlogged-day reminders scheduled last time, if they're still on.
      specs.addAll([
        for (final spec in _scheduler.storedSpecs)
          if (spec.kind.needsFacts && _stillOn(spec.kind, settings)) spec,
      ]);
    }
    final quiet = own.quietHours;
    final applied = _applied;
    if (applied != null &&
        listEquals(specs, applied.$1) &&
        listEquals(quiet, applied.$2)) {
      return;
    }
    await ready;
    await _scheduler.apply(
      specs,
      quiet: quiet,
      held: (
        title: l10n.reminderHeldTitle,
        body: (labels) => l10n.reminderHeldBody(labels.join(', ')),
        channelName: l10n.reminderHeldChannel,
      ),
    );
    _applied = (specs, quiet);
  }

  /// Reminders are on by default, and from Android 13 nothing shows until the
  /// user allows notifications. So the app asks once, the first time it has
  /// something to schedule. After that it's up to Settings.
  Future<void> _askOnce() async {
    final store = _ref.read(deviceStoreProvider);
    if (store.getBool(DeviceKeys.notificationsAsked) ?? false) return;
    if (!_ref.read(reminderSettingsProvider).anyEnabled &&
        _ref.read(ownRemindersProvider).reminders.isEmpty) {
      return;
    }
    if (await _gateway.notificationsAllowed()) return;
    if (_ref.read(appLockProvider)) {
      // Not over the lock screen: Android's prompt would dismiss the
      // fingerprint prompt. Ask once the app is unlocked.
      late final ProviderSubscription<bool> unlocked;
      unlocked = _ref.listen(appLockProvider, (_, locked) {
        if (locked) return;
        unlocked.close();
        _enqueue(_askOnce).ignore();
      });
      return;
    }
    await requestNotifications();
  }

  static bool _stillOn(ReminderKind kind, ReminderSettings settings) =>
      switch (kind) {
        ReminderKind.morning => settings.morningEnabled,
        ReminderKind.evening => settings.eveningEnabled,
        ReminderKind.measurements => settings.measurementsEnabled,
        ReminderKind.unlogged => settings.unloggedEnabled,
        ReminderKind.goal =>
          settings.eveningEnabled || !settings.eveningSetByUser,
        ReminderKind.custom => false,
      };

  void _resumed() {
    _ref.invalidate(reminderPermissionsProvider);
    _enqueue(() async {
      if (!_active) return;
      await ready;
      if (_factsStale) {
        await _loadFacts();
        // Schedules everything again, in today's timezone.
        _applied = null;
        await _apply();
      } else {
        await _scheduler.rescheduleIfStale();
      }
    }).ignore();
  }

  void _opened(String? payload) {
    final route = reminderRoute(payload);
    if (route != null) _ref.read(routerProvider).go(route);
  }

  /// Runs [work] after whatever is already queued. A failure (the plugin
  /// missing, Android refusing) must never take the app down with it.
  Future<void> _enqueue(Future<void> Function() work) {
    final done = _queue.then((_) => work()).catchError((Object _) {});
    _queue = done;
    return done;
  }
}
