import 'package:relentless/features/settings/sources/app_usage.dart';

/// The phone's record of app time, for tests. Made-up apps.
class FakeAppUsage implements AppUsage {
  FakeAppUsage({
    this.access = true,
    this.installed = const [],
    this.recorded = const [],
  });

  bool access;
  List<UsageApp> installed;
  List<UsageRun> recorded;
  int settingsOpened = 0;

  /// The packages each read asked for.
  final reads = <Set<String>>[];

  @override
  Future<bool> hasAccess() async => access;

  @override
  Future<bool> openSettings() async {
    settingsOpened++;
    return true;
  }

  @override
  Future<List<UsageApp>> apps() async => installed;

  @override
  Future<List<UsageRun>> runs(
    Set<String> packages,
    DateTime from,
    DateTime to,
  ) async {
    reads.add(packages);
    return [
      for (final run in recorded)
        if (packages.contains(run.package)) run,
    ];
  }
}
