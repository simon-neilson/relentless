import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../core/device_store.dart';
import '../log/log_date.dart';
import 'reminder_plan.dart';

/// What a reminder of your own opens when it's tapped (FR-NOT-03).
enum OwnReminderTie { habit, goal, session }

/// One reminder of your own: a name, the days of the week and a time, and
/// what tapping it opens (FR-NOT-03).
@immutable
class OwnReminder {
  const OwnReminder({
    required this.id,
    required this.name,
    required this.days,
    required this.minuteOfDay,
    this.tie,
    this.tieId,
    this.tieName,
    this.done = false,
  });

  factory OwnReminder.fromApi(CustomReminder r) => OwnReminder(
    id: r.id ?? '',
    name: r.name ?? '',
    days: {
      for (final day in r.days ?? const <CustomReminderDaysItem>[])
        day.index + 1,
    },
    minuteOfDay: r.minuteOfDay ?? 0,
    tie: switch (r.tie) {
      CustomReminderTie.habit => OwnReminderTie.habit,
      CustomReminderTie.goal => OwnReminderTie.goal,
      CustomReminderTie.session => OwnReminderTie.session,
      _ => null,
    },
    tieId: r.tieId,
    tieName: r.tieName,
    done: r.doneOnDate ?? false,
  );

  final String id;
  final String name;

  /// ISO weekdays: Monday is 1 and Sunday 7.
  final Set<int> days;

  /// Minutes after midnight on the phone's clock.
  final int minuteOfDay;

  final OwnReminderTie? tie;
  final String? tieId;

  /// The habit's, goal's or session's name. Null when what it was tied to has
  /// gone, and then it opens Today.
  final String? tieName;

  /// The habit is ticked, or the session done, on [OwnReminders.date].
  final bool done;

  /// Whether what it's tied to is still there.
  bool get tied => tie != null && tieId != null && tieName != null;

  CustomReminderRequest toRequest({String? id}) => CustomReminderRequest(
    id: id,
    name: name,
    days: [
      for (final day in (days.toList()..sort()))
        CustomReminderRequestDaysItem.values[day - 1],
    ],
    minuteOfDay: minuteOfDay,
    tie: switch (tie) {
      OwnReminderTie.habit => CustomReminderRequestTie.habit,
      OwnReminderTie.goal => CustomReminderRequestTie.goal,
      OwnReminderTie.session => CustomReminderRequestTie.session,
      null => null,
    },
    tieId: tie == null ? null : tieId,
  );

  @override
  bool operator ==(Object other) =>
      other is OwnReminder &&
      other.id == id &&
      other.name == name &&
      setEquals(other.days, days) &&
      other.minuteOfDay == minuteOfDay &&
      other.tie == tie &&
      other.tieId == tieId &&
      other.tieName == tieName &&
      other.done == done;

  @override
  int get hashCode => Object.hash(
    id,
    name,
    Object.hashAllUnordered(days),
    minuteOfDay,
    tie,
    tieId,
    tieName,
    done,
  );
}

/// The user's own reminders and quiet hours, as last heard from the API.
@immutable
class OwnReminders {
  const OwnReminders({
    this.reminders = const [],
    this.quietHours = const [],
    this.maxCustom = 8,
    this.date,
  });

  factory OwnReminders.fromApi(RemindersResponse response, {String? date}) =>
      OwnReminders(
        reminders: [
          for (final r in response.reminders ?? const <CustomReminder>[])
            OwnReminder.fromApi(r),
        ],
        quietHours: [
          for (final q in response.quietHours ?? const <QuietPeriod>[])
            QuietSpan(
              days: {
                for (final day in q.days ?? const <QuietPeriodDaysItem>[])
                  day.index + 1,
              },
              startMinute: q.startMinute ?? 0,
              endMinute: q.endMinute ?? 0,
            ),
        ],
        maxCustom: response.maxCustom ?? 8,
        date: date,
      );

  final List<OwnReminder> reminders;
  final List<QuietSpan> quietHours;

  /// The most reminders of your own (`reminders.maxCustom`).
  final int maxCustom;

  /// The day [OwnReminder.done] is about, as 2026-12-02.
  final String? date;

  bool get full => reminders.length >= maxCustom;

  OwnReminders copyWith({
    List<OwnReminder>? reminders,
    List<QuietSpan>? quietHours,
  }) => OwnReminders(
    reminders: reminders ?? this.reminders,
    quietHours: quietHours ?? this.quietHours,
    maxCustom: maxCustom,
    date: date,
  );

  @override
  bool operator ==(Object other) =>
      other is OwnReminders &&
      listEquals(other.reminders, reminders) &&
      listEquals(other.quietHours, quietHours) &&
      other.maxCustom == maxCustom &&
      other.date == date;

  @override
  int get hashCode => Object.hash(
    Object.hashAll(reminders),
    Object.hashAll(quietHours),
    maxCustom,
    date,
  );
}

/// The user's own reminders and quiet hours (FR-NOT-03, FR-NOT-04). They're
/// saved to the account; the phone keeps a copy so Settings and the
/// scheduler have them offline.
final ownRemindersProvider =
    NotifierProvider<OwnRemindersController, OwnReminders>(
      OwnRemindersController.new,
    );

class OwnRemindersController extends Notifier<OwnReminders> {
  /// The API's answer as last saved, with the day it was asked about.
  Map<String, Object?>? _raw;

  @override
  OwnReminders build() {
    final cached = ref
        .read(deviceStoreProvider)
        .getString(DeviceKeys.ownReminders);
    if (cached == null) return const OwnReminders();
    try {
      final json = jsonDecode(cached) as Map<String, Object?>;
      _raw = json;
      return OwnReminders.fromApi(
        RemindersResponse.fromJson(
          (json['response']! as Map).cast<String, Object?>(),
        ),
        date: json['date'] as String?,
      );
    } on Object {
      return const OwnReminders();
    }
  }

  @override
  bool updateShouldNotify(OwnReminders previous, OwnReminders next) =>
      previous != next;

  String get _today => isoDate(todayBy(ref.read(clockProvider)));

  RemindersClient get _api => ref.read(apiProvider).reminders;

  /// Fetches them from the server, with whether each is done today.
  Future<void> sync() async {
    final today = _today;
    await _save(await _api.getReminders(date: today), today);
  }

  /// Adds [reminder]. Its id is ignored: the server makes one.
  Future<void> add(OwnReminder reminder) async {
    await _api.postReminders(body: reminder.toRequest(), date: _today);
    await sync();
  }

  Future<void> change(OwnReminder reminder) async {
    await _api.putRemindersById(
      id: reminder.id,
      body: reminder.toRequest(),
      date: _today,
    );
    await sync();
  }

  Future<void> remove(String id) async {
    await _api.deleteRemindersById(id: id);
    await sync();
  }

  /// Saves every quiet period, replacing those there were.
  Future<void> setQuietHours(List<QuietSpan> periods) async {
    final saved = await _api.putRemindersQuietHours(
      body: QuietHoursRequest(
        periods: [
          for (final period in periods)
            QuietPeriodInput(
              days: [
                for (final day in (period.days.toList()..sort()))
                  QuietPeriodInputDaysItem.values[day - 1],
              ],
              startMinute: period.startMinute,
              endMinute: period.endMinute,
            ),
        ],
      ),
    );
    final raw = _raw;
    final response = raw == null
        ? RemindersResponse(
            reminders: const [],
            quietHours: saved.periods,
            maxCustom: state.maxCustom,
          )
        : RemindersResponse.fromJson({
            ...(raw['response']! as Map).cast<String, Object?>(),
            'quietHours': [
              for (final period in saved.periods ?? const <QuietPeriod>[])
                period.toJson(),
            ],
          });
    await _save(response, state.date);
  }

  Future<void> _save(RemindersResponse response, String? date) async {
    final raw = {'response': response.toJson(), 'date': date};
    _raw = raw;
    await ref
        .read(deviceStoreProvider)
        .setString(DeviceKeys.ownReminders, jsonEncode(raw));
    state = OwnReminders.fromApi(response, date: date);
  }
}
