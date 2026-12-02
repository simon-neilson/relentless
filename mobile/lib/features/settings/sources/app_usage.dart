import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../api/api_providers.dart';
import '../../../api/generated/relentless_api.dart';

/// Whether the phone's record of time in apps you name can be connected
/// (FR-SRC-06). Off until its explain screen has been seen and agreed: it
/// changes the privacy notice (§9.1). Tests turn it on.
// INTEGRATION(sources): turn on once the explain screen is agreed and the
// privacy notice names this source (§9.1, FR-SRC-05).
final phoneAppUsageEnabledProvider = Provider<bool>((ref) => false);

/// The source key whose records this phone reads with [AppUsage].
const appUsageSource = 'phone_app_usage';

/// How far back each read looks. Resending is harmless: the server keeps
/// each run's own id, so a run read twice is still one session.
const appUsageLookBack = Duration(days: 3);

/// Runs of one app closer together than this are one session, such as a
/// glance at a message in the middle.
const appUsageGap = Duration(minutes: 2);

/// An app with a launcher icon on this phone.
typedef UsageApp = ({String package, String name});

/// One run of an app in front, as the phone recorded it.
typedef UsageRun = ({String package, DateTime start, DateTime end});

/// The phone's own record of when apps were in front (Android usage access).
/// Only the packages asked for are read.
abstract class AppUsage {
  Future<bool> hasAccess();

  /// Opens the phone's usage access settings.
  Future<bool> openSettings();

  Future<List<UsageApp>> apps();

  Future<List<UsageRun>> runs(Set<String> packages, DateTime from, DateTime to);
}

class PlatformAppUsage implements AppUsage {
  static const _channel = MethodChannel('app.relentless/app_usage');

  @override
  Future<bool> hasAccess() async =>
      await _channel.invokeMethod<bool>('hasAccess') ?? false;

  @override
  Future<bool> openSettings() async =>
      await _channel.invokeMethod<bool>('openSettings') ?? false;

  @override
  Future<List<UsageApp>> apps() async {
    final list = await _channel.invokeListMethod<Map<Object?, Object?>>('apps');
    return [
      for (final app in list ?? const <Map<Object?, Object?>>[])
        (package: app['package']! as String, name: app['name']! as String),
    ];
  }

  @override
  Future<List<UsageRun>> runs(
    Set<String> packages,
    DateTime from,
    DateTime to,
  ) async {
    final list = await _channel.invokeListMethod<Map<Object?, Object?>>(
      'runs',
      {
        'packages': packages.toList(),
        'from': from.millisecondsSinceEpoch,
        'to': to.millisecondsSinceEpoch,
        'gapMillis': appUsageGap.inMilliseconds,
      },
    );
    return [
      for (final run in list ?? const <Map<Object?, Object?>>[])
        (
          package: run['package']! as String,
          start: DateTime.fromMillisecondsSinceEpoch(run['start']! as int),
          end: DateTime.fromMillisecondsSinceEpoch(run['end']! as int),
        ),
    ];
  }
}

final appUsageProvider = Provider<AppUsage>((ref) => PlatformAppUsage());

/// Reads the mapped apps' runs and sends them (FR-SRC-03). Nothing happens
/// unless the switch is on, the source is connected and usage access is on.
/// Only the apps in the mapping are read.
Future<void> syncAppUsage(
  RelentlessApi api,
  AppUsage usage, {
  DateTime? now,
}) async {
  final sources = (await api.sources.getSources()).sources ?? const [];
  final source = sources.where((s) => s.key == appUsageSource).firstOrNull;
  final mapping = source?.connection?.mapping ?? const [];
  if (mapping.isEmpty || !await usage.hasAccess()) return;
  final to = now ?? DateTime.now();
  final runs = await usage.runs(
    {for (final item in mapping) item.label},
    to.subtract(appUsageLookBack),
    to,
  );
  for (var i = 0; i < runs.length; i += 500) {
    final batch = runs.skip(i).take(500);
    await api.sources.postSourcesByKeyRecords(
      key: appUsageSource,
      body: SourceRecordsRequest(
        records: [
          for (final run in batch)
            SourceRecordInput(
              externalId: '${run.package}:${run.start.millisecondsSinceEpoch}',
              label: run.package,
              startAt: run.start.toUtc(),
              endAt: run.end.toUtc(),
            ),
        ],
      ),
    );
  }
}

/// Reads the phone's record of the apps you named when the signed-in app
/// opens and each time it comes back to the front, if it's switched on.
class AppUsageSyncOnOpen extends ConsumerStatefulWidget {
  const AppUsageSyncOnOpen({super.key, required this.child});

  final Widget child;

  @override
  ConsumerState<AppUsageSyncOnOpen> createState() => _AppUsageSyncOnOpenState();
}

class _AppUsageSyncOnOpenState extends ConsumerState<AppUsageSyncOnOpen>
    with WidgetsBindingObserver {
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    WidgetsBinding.instance.addPostFrameCallback((_) => _sync());
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) _sync();
  }

  void _sync() {
    if (!mounted || !ref.read(phoneAppUsageEnabledProvider)) return;
    // Its last sync and any failure show on the source's screen.
    unawaited(
      syncAppUsage(
        ref.read(apiProvider),
        ref.read(appUsageProvider),
      ).catchError((Object _) {}),
    );
  }

  @override
  Widget build(BuildContext context) => widget.child;
}
