import 'package:intl/intl.dart';

import '../../../api/generated/relentless_api.dart';
import '../../../l10n/app_localizations.dart';
import 'sync_types.dart';

/// A data type and where it stands, as the sync status lists it.
typedef TypeAndStatus = (SyncType, TypeStatus);

/// Quiet types: ones that usually arrive and haven't lately (FR-DEV-07).
/// Those the user ignores until they're back don't warn.
bool isQuiet(TypeStatus s) =>
    s.health == TypeStatusHealth.stale && s.ignored != true;

bool isIgnored(TypeStatus s) =>
    s.health == TypeStatusHealth.stale && s.ignored == true;

/// A device or app, the way Health Connect names it: a model and a package.
/// Display only: no source is preferred over another (FR-DEV-06).
class DataSource {
  const DataSource({this.device, this.app});

  factory DataSource.of(TypeSource s) =>
      DataSource(device: _blank(s.device), app: _blank(s.app));

  final String? device;
  final String? app;

  /// What tells this source from another: the device where Health Connect
  /// names one, else the app.
  String? get key => device ?? app;

  /// A friendly name, where one is known, else the model or package.
  String? get name {
    if (device case final model?) return deviceName(model);
    if (app case final package?) return appName(package);
    return null;
  }

  static String? _blank(String? s) => s == null || s.trim().isEmpty ? null : s;
}

/// Samsung names its devices by model code. The families are stable, so a
/// prefix is enough to say what kind of device it is. Anything else shows as
/// Health Connect named it.
String deviceName(String model) {
  final m = model.trim().toUpperCase();
  for (final (prefix, name) in _deviceFamilies) {
    if (m.startsWith(prefix)) return name;
  }
  return model.trim();
}

const _deviceFamilies = [
  ('SM-R8', 'Galaxy Watch'),
  ('SM-R9', 'Galaxy Watch'),
  ('SM-L', 'Galaxy Watch'),
  ('SM-Q5', 'Galaxy Ring'),
  ('SM-S', 'Galaxy phone'),
  ('SM-G', 'Galaxy phone'),
  ('SM-N', 'Galaxy phone'),
  ('SM-A', 'Galaxy phone'),
  ('SM-F', 'Galaxy phone'),
];

/// Health apps by package. Anything else shows its package.
String appName(String package) => _apps[package] ?? package;

const _apps = {
  'com.sec.android.app.shealth': 'Samsung Health',
  'com.google.android.apps.fitness': 'Google Fit',
  'com.google.android.apps.healthdata': 'Health Connect',
  'com.fitbit.FitbitMobile': 'Fitbit',
  'com.withings.wiscale2': 'Withings',
  'com.garmin.android.apps.connectmobile': 'Garmin Connect',
  'com.ouraring.oura': 'Oura',
  'com.huami.watch.hmwatchmanager': 'Zepp',
  'com.mi.health': 'Mi Fitness',
  'com.xiaomi.wearable': 'Mi Fitness',
  'com.huawei.health': 'Huawei Health',
  'fi.polar.polarflow': 'Polar Flow',
  'com.renpho.health': 'Renpho',
  'com.eufylife.smarthome': 'eufyLife',
};

/// Where a type's newest data came from; null when Health Connect didn't say.
DataSource? lastSource(TypeStatus s) {
  final sources = s.sources ?? const <TypeSource>[];
  if (sources.isEmpty) return null;
  final source = DataSource.of(sources.first);
  return source.key == null ? null : source;
}

/// Quiet types from one device or app, and what probably happened.
class QuietGroup {
  const QuietGroup({
    required this.types,
    required this.since,
    this.source,
    this.replacedBy,
  });

  final List<TypeAndStatus> types;

  /// When the newest data of any of them arrived.
  final DateTime since;

  /// Where their data came from, if known.
  final DataSource? source;

  /// Another device that has since sent types this one used to.
  final DataSource? replacedBy;

  /// One plain line on what probably happened (FR-DEV-07).
  String insight(AppLocalizations l10n) {
    final names = joinNames(l10n, [for (final (t, _) in types) t.label(l10n)]);
    final date = DateFormat('d MMM').format(since.toLocal());
    var from = source?.name;
    var newer = replacedBy?.name;
    // Two of the same kind, such as one Galaxy phone for another: tell them
    // apart by model.
    if (from != null && from == newer) {
      from = source?.device ?? from;
      newer = replacedBy?.device ?? newer;
    }
    if (from != null && newer != null) {
      return l10n.quietReplaced(names, date, newer, from);
    }
    if (from != null) {
      return types.length == 1
          ? l10n.quietFromSourceOne(names, date, from)
          : l10n.quietFromSourceMany(names, date, from);
    }
    return types.length == 1
        ? l10n.quietUnknownOne(names, date)
        : l10n.quietUnknownMany(names, date);
  }
}

/// "A", "A and B", "A, B and C".
String joinNames(AppLocalizations l10n, List<String> names) => switch (names) {
  [] => '',
  [final one] => one,
  _ => l10n.listAnd(names.sublist(0, names.length - 1).join(', '), names.last),
};

/// Types with no known source join a group that stopped within this long of
/// them.
const joinWithin = Duration(hours: 12);

/// Groups [all]'s quiet types by where their data last came from, newest
/// first, and spots a device another one has replaced (FR-DEV-07).
List<QuietGroup> quietGroups(
  List<TypeAndStatus> all, {
  bool Function(TypeStatus) which = isQuiet,
}) {
  final quiet = [
    for (final entry in all)
      if (which(entry.$2) && entry.$2.lastArrivedAt != null) entry,
  ];
  final bySource = <String, List<TypeAndStatus>>{};
  final unknown = <TypeAndStatus>[];
  for (final entry in quiet) {
    final key = lastSource(entry.$2)?.key;
    if (key == null) {
      unknown.add(entry);
    } else {
      bySource.putIfAbsent(key, () => []).add(entry);
    }
  }
  DateTime newest(List<TypeAndStatus> types) => types
      .map((e) => e.$2.lastArrivedAt!)
      .reduce((a, b) => a.isAfter(b) ? a : b);

  final loose = <List<TypeAndStatus>>[];
  for (final entry in unknown) {
    final at = entry.$2.lastArrivedAt!;
    final near = bySource.values.where(
      (types) => newest(types).difference(at).abs() <= joinWithin,
    );
    if (near.isNotEmpty) {
      near.first.add(entry);
    } else {
      loose.add([entry]);
    }
  }

  final groups = [
    for (final types in bySource.values)
      QuietGroup(
        types: types,
        since: newest(types),
        source: lastSource(
          types.firstWhere((e) => lastSource(e.$2) != null).$2,
        ),
        replacedBy: _replacement(
          all,
          lastSource(types.firstWhere((e) => lastSource(e.$2) != null).$2)!,
        ),
      ),
    for (final types in loose) QuietGroup(types: types, since: newest(types)),
  ]..sort((a, b) => b.since.compareTo(a.since));
  return groups;
}

/// A device that started sending a type around when [old] stopped sending
/// it, if any: a phone change, say. One that sent it all along, such as the
/// phone counting steps beside a watch, hasn't replaced anything.
DataSource? _replacement(List<TypeAndStatus> all, DataSource old) {
  for (final (_, s) in all) {
    if (s.health == TypeStatusHealth.stale) continue;
    final sources = s.sources ?? const <TypeSource>[];
    if (sources.length < 2) continue;
    final newest = sources.first;
    final now = DataSource.of(newest);
    if (now.key == null || now.key == old.key) continue;
    final before = sources
        .skip(1)
        .where((t) => DataSource.of(t).key == old.key)
        .firstOrNull;
    final started = newest.firstArrivedAt;
    final stopped = before?.lastArrivedAt;
    if (started == null || stopped == null) continue;
    if (!started.isBefore(stopped.subtract(replacedWithin))) return now;
  }
  return null;
}

/// A device that started sending no earlier than this before another stopped
/// is taken to have replaced it.
const replacedWithin = Duration(days: 3);
