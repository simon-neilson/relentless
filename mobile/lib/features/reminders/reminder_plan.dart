import 'package:flutter/foundation.dart';

import 'reminder_spec.dart';

/// Minutes in a week, Monday 00:00 to the next.
const minutesInWeek = 7 * 24 * 60;

/// One quiet period as the user sets it (FR-NOT-04): on each of [days] it
/// starts at [startMinute] and ends at [endMinute], the next day when that's
/// earlier, as overnight.
@immutable
class QuietSpan {
  const QuietSpan({
    required this.days,
    required this.startMinute,
    required this.endMinute,
  });

  /// Null when the stored JSON isn't one.
  static QuietSpan? fromJson(Map<String, Object?> json) {
    final days = json['days'];
    final start = json['startMinute'];
    final end = json['endMinute'];
    if (days is! List || start is! int || end is! int) return null;
    return QuietSpan(
      days: {
        for (final day in days)
          if (day is int && day >= 1 && day <= 7) day,
      },
      startMinute: start,
      endMinute: end,
    );
  }

  /// ISO weekdays it starts on: Monday is 1 and Sunday 7.
  final Set<int> days;
  final int startMinute;
  final int endMinute;

  /// How long it lasts, in minutes.
  int get length => (endMinute - startMinute) % (24 * 60);

  Map<String, Object?> toJson() => {
    'days': days.toList()..sort(),
    'startMinute': startMinute,
    'endMinute': endMinute,
  };

  @override
  bool operator ==(Object other) =>
      other is QuietSpan &&
      setEquals(other.days, days) &&
      other.startMinute == startMinute &&
      other.endMinute == endMinute;

  @override
  int get hashCode =>
      Object.hash(Object.hashAllUnordered(days), startMinute, endMinute);
}

/// Every quiet period laid on one week, overlaps joined, so a reminder held
/// by one period that ends inside another is held until that one ends too.
/// Times are minutes from Monday 00:00.
@immutable
class QuietWeek {
  factory QuietWeek(List<QuietSpan> spans) {
    final pieces = <(int, int)>[];
    for (final span in spans) {
      if (span.length == 0) continue;
      for (final day in span.days) {
        final start = (day - 1) * 24 * 60 + span.startMinute;
        final end = start + span.length;
        if (end <= minutesInWeek) {
          pieces.add((start, end));
        } else {
          // Sunday night into Monday morning.
          pieces
            ..add((start, minutesInWeek))
            ..add((0, end - minutesInWeek));
        }
      }
    }
    pieces.sort((a, b) => a.$1.compareTo(b.$1));
    final merged = <(int, int)>[];
    for (final piece in pieces) {
      if (merged.isNotEmpty && piece.$1 <= merged.last.$2) {
        final last = merged.removeLast();
        merged.add((last.$1, piece.$2 > last.$2 ? piece.$2 : last.$2));
      } else {
        merged.add(piece);
      }
    }
    if (merged.length == 1 &&
        merged.first.$1 == 0 &&
        merged.first.$2 == minutesInWeek) {
      return const QuietWeek._([], always: true);
    }
    // One that runs over the end of the week carries on into Monday's.
    if (merged.length > 1 &&
        merged.first.$1 == 0 &&
        merged.last.$2 == minutesInWeek) {
      final first = merged.removeAt(0);
      final last = merged.removeLast();
      merged.add((last.$1, minutesInWeek + first.$2));
    }
    return QuietWeek._(merged);
  }

  const QuietWeek._(this._spans, {this.always = false});

  static const none = QuietWeek._([]);

  /// Joined quiet periods, as (start, end). An end past [minutesInWeek] runs
  /// on into the next week.
  final List<(int, int)> _spans;

  /// Quiet the whole week round: nothing would ever arrive.
  final bool always;

  bool get isEmpty => _spans.isEmpty && !always;

  /// When the quiet period that [minuteOfWeek] falls in ends, in minutes from
  /// Monday 00:00; null when it isn't in one. A period includes its start but
  /// not its end, so a reminder at the very minute quiet hours end arrives.
  int? heldUntil(int minuteOfWeek) {
    for (final (start, end) in _spans) {
      if ((minuteOfWeek >= start && minuteOfWeek < end) ||
          (minuteOfWeek + minutesInWeek >= start &&
              minuteOfWeek + minutesInWeek < end)) {
        return end % minutesInWeek;
      }
    }
    return null;
  }
}

/// The minute of the week, from Monday 00:00, of [minuteOfDay] on ISO
/// [weekday].
int minuteOfWeek(int weekday, int minuteOfDay) =>
    (weekday - 1) * 24 * 60 + minuteOfDay;

/// The words for the one notification that says what quiet hours held.
typedef HeldWording = ({
  String title,
  String Function(List<String> labels) body,
  String channelName,
});

/// One notification to set on the phone: a [ReminderSpec] on a day of the
/// week, or every day, with its own id. Kept on the phone as JSON, so it can
/// be set again with no API and no screens.
@immutable
class PlannedReminder {
  const PlannedReminder({
    required this.id,
    required this.channelId,
    required this.channelName,
    required this.title,
    required this.body,
    required this.payload,
    required this.minuteOfDay,
    required this.showOnLockScreen,
    this.weekday,
    this.repeats = true,
    this.skipToday = false,
  });

  static PlannedReminder? fromJson(Map<String, Object?> json) {
    final id = json['id'];
    final minuteOfDay = json['minuteOfDay'];
    final weekday = json['weekday'];
    if (id is! int ||
        minuteOfDay is! int ||
        (weekday != null && weekday is! int) ||
        json['channelId'] is! String ||
        json['channelName'] is! String ||
        json['title'] is! String ||
        json['body'] is! String ||
        json['payload'] is! String) {
      return null;
    }
    return PlannedReminder(
      id: id,
      channelId: json['channelId']! as String,
      channelName: json['channelName']! as String,
      title: json['title']! as String,
      body: json['body']! as String,
      payload: json['payload']! as String,
      minuteOfDay: minuteOfDay,
      weekday: weekday as int?,
      showOnLockScreen: json['showOnLockScreen'] == true,
      repeats: json['repeats'] != false,
      skipToday: json['skipToday'] == true,
    );
  }

  final int id;
  final String channelId;
  final String channelName;
  final String title;
  final String body;
  final String payload;
  final int minuteOfDay;

  /// The ISO weekday it comes on each week; null for every day.
  final int? weekday;

  final bool showOnLockScreen;
  final bool repeats;
  final bool skipToday;

  Map<String, Object?> toJson() => {
    'id': id,
    'channelId': channelId,
    'channelName': channelName,
    'title': title,
    'body': body,
    'payload': payload,
    'minuteOfDay': minuteOfDay,
    'weekday': weekday,
    'showOnLockScreen': showOnLockScreen,
    'repeats': repeats,
    'skipToday': skipToday,
  };

  PlannedReminder _copy({int? id, int? weekday, bool daily = false}) =>
      PlannedReminder(
        id: id ?? this.id,
        channelId: channelId,
        channelName: channelName,
        title: title,
        body: body,
        payload: payload,
        minuteOfDay: minuteOfDay,
        weekday: daily ? null : weekday ?? this.weekday,
        showOnLockScreen: showOnLockScreen,
        repeats: repeats,
        skipToday: skipToday,
      );

  /// Everything but the id and the day, to find the same notification on
  /// every day of the week.
  String get _sameness => [
    channelId,
    channelName,
    title,
    body,
    payload,
    minuteOfDay,
    showOnLockScreen,
    repeats,
    skipToday,
  ].join('\u0000');

  @override
  bool operator ==(Object other) =>
      other is PlannedReminder &&
      other.id == id &&
      other.weekday == weekday &&
      other._sameness == _sameness;

  @override
  int get hashCode => Object.hash(id, weekday, _sameness);

  @override
  String toString() => 'PlannedReminder(${toJson()})';
}

/// Notification ids: reminders keep to 9100–9999, so other features'
/// notifications (the rest timer, say) can't collide with them. Each
/// reminder has a block of 8: every day, then Monday to Sunday. A built-in
/// reminder on every day keeps its old id, 9101 to 9104, in block 0.
int plannedId(int block, int? weekday) => 9100 + block * 8 + (weekday ?? 0);

/// The block a spec's notifications take: 1 to 4 for the built-in reminders,
/// 10 to 17 for the user's own. Blocks from 20 hold what quiet hours held.
int _block(ReminderSpec spec) =>
    spec.kind == ReminderKind.custom ? 10 + spec.slot : spec.kind.index + 1;

const _firstHeldBlock = 20;

/// The most notifications for held reminders, keeping inside 9999.
const _maxHeld = 90;

/// Works out the notifications for [specs] (FR-NOT-01, FR-NOT-03), with what
/// falls in [quiet] hours held until they end (FR-NOT-04).
///
/// - A reminder on every day, none of them quiet, is one daily notification.
///   Otherwise it's one a week for each day it comes on.
/// - What a quiet period held comes when it ends, in one notification: the
///   reminder itself if it held just one, or [held]'s summary naming each.
/// - A reminder that shows just once is planned as it is: the scheduler moves
///   it to the end of the quiet period it falls in, once it knows the day.
List<PlannedReminder> planReminders(
  List<ReminderSpec> specs, {
  QuietWeek quiet = QuietWeek.none,
  HeldWording? held,
}) {
  final planned = <PlannedReminder>[];
  // By when each quiet period ends: what it held, in order.
  final holding = <int, List<ReminderSpec>>{};
  for (final spec in specs) {
    planned.addAll(_planSpec(spec, quiet, holding));
  }
  return planned..addAll(_spreadHeld(_heldAtEnds(holding, held)));
}

PlannedReminder _plan(ReminderSpec spec, int? weekday, {int? minuteOfDay}) =>
    PlannedReminder(
      // A built-in reminder every day keeps the id it always had.
      id: weekday == null && spec.kind != ReminderKind.custom
          ? spec.kind.notificationId
          : plannedId(_block(spec), weekday),
      channelId: 'reminders.${spec.channelKey}',
      channelName: spec.channelName,
      title: spec.title,
      body: spec.body,
      payload: spec.payload,
      minuteOfDay: minuteOfDay ?? spec.minuteOfDay,
      weekday: weekday,
      showOnLockScreen: spec.showOnLockScreen,
      repeats: spec.repeats,
      skipToday: spec.skipToday,
    );

/// One spec's notifications outside quiet hours; what falls in them goes in
/// [holding], by when they end.
List<PlannedReminder> _planSpec(
  ReminderSpec spec,
  QuietWeek quiet,
  Map<int, List<ReminderSpec>> holding,
) {
  if (!spec.repeats) return [if (!quiet.always) _plan(spec, null)];
  if (quiet.always) return const [];
  final free = <int>[];
  for (final day in spec.everyDay) {
    final until = quiet.heldUntil(minuteOfWeek(day, spec.minuteOfDay));
    if (until == null) {
      free.add(day);
    } else {
      (holding[until] ??= []).add(spec);
    }
  }
  if (free.length == 7) return [_plan(spec, null)];
  return [for (final day in free) _plan(spec, day)];
}

/// What each quiet period held, at its end: the reminder itself if it held
/// one, or a summary naming each.
List<PlannedReminder> _heldAtEnds(
  Map<int, List<ReminderSpec>> holding,
  HeldWording? held,
) {
  final heldOnes = <PlannedReminder>[];
  for (final until in holding.keys.toList()..sort()) {
    final weekday = until ~/ (24 * 60) + 1;
    final minuteOfDay = until % (24 * 60);
    final specs = holding[until]!;
    if (specs.length == 1 || held == null) {
      for (final spec in specs) {
        heldOnes.add(_plan(spec, weekday, minuteOfDay: minuteOfDay));
      }
      continue;
    }
    heldOnes.add(
      PlannedReminder(
        id: 0,
        channelId: 'reminders.held',
        channelName: held.channelName,
        title: held.title,
        body: held.body([for (final spec in specs) spec.heldLabel]),
        payload: ReminderKind.custom.name,
        minuteOfDay: minuteOfDay,
        weekday: weekday,
        showOnLockScreen: specs.every((spec) => spec.showOnLockScreen),
        skipToday: specs.every((spec) => spec.skipToday),
      ),
    );
  }
  return heldOnes;
}

/// The held notifications in their blocks, the same on every day made one.
List<PlannedReminder> _spreadHeld(List<PlannedReminder> heldOnes) {
  final planned = <PlannedReminder>[];
  final byKind = <String, List<PlannedReminder>>{};
  for (final one in heldOnes) {
    (byKind[one._sameness] ??= []).add(one);
  }
  var block = _firstHeldBlock;
  for (final group in byKind.values) {
    if (block >= _firstHeldBlock + _maxHeld) break;
    final days = {for (final one in group) one.weekday};
    if (days.length == 7) {
      planned.add(group.first._copy(id: plannedId(block, null), daily: true));
    } else {
      for (final one in group) {
        planned.add(one._copy(id: plannedId(block, one.weekday)));
      }
    }
    block++;
  }
  return planned;
}
