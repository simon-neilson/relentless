import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/build_info.dart';
import '../../core/clock.dart';
import '../../core/device_store.dart';
import '../train/watch_link.dart';
import '../train/watch_settings.dart';

/// What the server says about a build (SPEC FR-UPD-01).
enum UpdateLevel { upToDate, available, needed }

/// The update check's last answer, for the phone and its watch app
/// (SPEC §4.29, D79).
@immutable
class AppUpdateState {
  const AppUpdateState({
    this.app = UpdateLevel.upToDate,
    this.watch = UpdateLevel.upToDate,
    this.latestVersion,
    this.latestBuild,
    this.downloadUrl,
    this.watchDownloadUrl,
    this.checkedAt,
    this.checking = false,
    this.failed = false,
    this.dismissed = false,
  });

  final UpdateLevel app;
  final UpdateLevel watch;

  /// The latest published phone build: its versionName and versionCode.
  final String? latestVersion;
  final int? latestBuild;

  final String? downloadUrl;
  final String? watchDownloadUrl;

  /// When the server last answered; null until it has.
  final DateTime? checkedAt;

  /// A check is under way.
  final bool checking;

  /// The last check asked for by hand couldn't reach the server.
  final bool failed;

  /// The Update strip was closed for the latest build (FR-UPD-03).
  final bool dismissed;

  /// The app is stopped until it's updated (FR-UPD-04).
  bool get needed => app == UpdateLevel.needed;

  /// What the strip says, or null when it doesn't show (FR-UPD-03,
  /// FR-UPD-06): never with the app stopped, and not once closed.
  UpdateStrip? get strip {
    if (needed || dismissed) return null;
    final appNewer = app == UpdateLevel.available;
    return switch (watch) {
      UpdateLevel.needed => UpdateStrip.watchNeeded,
      UpdateLevel.available when appNewer => UpdateStrip.both,
      UpdateLevel.available => UpdateStrip.watch,
      UpdateLevel.upToDate when appNewer => UpdateStrip.app,
      UpdateLevel.upToDate => null,
    };
  }

  /// What the watch is told to show in place of its start list
  /// (FR-UPD-06): `phone` while the phone needs an update, `watch` while the
  /// watch app does, otherwise nothing.
  String? get watchNotice => needed
      ? 'phone'
      : watch == UpdateLevel.needed
      ? 'watch'
      : null;

  AppUpdateState copyWith({bool? checking, bool? failed, bool? dismissed}) =>
      AppUpdateState(
        app: app,
        watch: watch,
        latestVersion: latestVersion,
        latestBuild: latestBuild,
        downloadUrl: downloadUrl,
        watchDownloadUrl: watchDownloadUrl,
        checkedAt: checkedAt,
        checking: checking ?? this.checking,
        failed: failed ?? this.failed,
        dismissed: dismissed ?? this.dismissed,
      );
}

/// What the Update strip says.
enum UpdateStrip { app, watch, both, watchNeeded }

/// This build's number, or null in a build without one, which never asks
/// (FR-UPD-05). Overridden in tests.
final currentBuildProvider = Provider<int?>((ref) => BuildInfo.buildNumber);

/// Asks the server about a build, and the watch app's when given.
typedef AppVersionFetch = Future<AppVersionResponse> Function({
  required String platform,
  required int build,
  int? watchBuild,
});

final appVersionFetchProvider = Provider<AppVersionFetch>((ref) {
  return ({required platform, required build, watchBuild}) => ref
      .read(apiProvider)
      .appVersions
      .getAppVersion(platform: platform, build: build, watchBuild: watchBuild);
});

/// The watch app's build, when it's on a watch paired with this phone and
/// the watch link is on (FR-WATCH-11); null otherwise.
final installedWatchBuildProvider = Provider<Future<int?> Function()>((ref) {
  return () async {
    if (!ref.read(watchEnabledProvider)) return null;
    try {
      final map = await const MethodChannel('app.relentless/watch')
          .invokeMethod<Map<Object?, Object?>>('status');
      if (map == null) return null;
      final status = WatchStatus.fromMap(map);
      return status.installed ? status.watchVersion : null;
    } on MissingPluginException {
      return null;
    } on PlatformException {
      return null;
    }
  };
});

/// Opens a download in the browser; false when nothing could open it.
final openDownloadProvider = Provider<Future<bool> Function(String url)>((ref) {
  return (url) async {
    try {
      return await launchUrl(
        Uri.parse(url),
        mode: LaunchMode.externalApplication,
      );
    } on PlatformException {
      return false;
    }
  };
});

final appUpdateProvider = NotifierProvider<AppUpdateController, AppUpdateState>(
  AppUpdateController.new,
);

/// Asks the server whether this build is up to date (SPEC FR-UPD-05): at
/// start, and on coming back to the front after [gap], or at once while the
/// app is stopped. A check that fails changes nothing.
class AppUpdateController extends Notifier<AppUpdateState> {
  /// How long the app is away before coming back asks again.
  static const gap = Duration(minutes: 30);

  /// How long ✕ hides the strip for (FR-UPD-03).
  static const dismissFor = Duration(days: 3);

  Future<void>? _checking;

  @override
  AppUpdateState build() {
    final build = ref.watch(currentBuildProvider);
    if (build == null) return const AppUpdateState();
    final lifecycle = AppLifecycleListener(onResume: _resumed);
    ref.onDispose(lifecycle.dispose);
    // Not during build: the first check starts as soon as it's done.
    Future.microtask(check);
    // Still older than the minimum the server last gave: stopped, offline
    // too, until the server says otherwise or the app is updated.
    final below = ref
        .read(deviceStoreProvider)
        .getInt(DeviceKeys.updateNeededBelow);
    return AppUpdateState(
      app: below != null && build < below
          ? UpdateLevel.needed
          : UpdateLevel.upToDate,
    );
  }

  void _resumed() {
    final checked = state.checkedAt;
    if (state.needed ||
        checked == null ||
        ref.read(clockProvider)().difference(checked) >= gap) {
      unawaited(check());
    }
  }

  /// Asks the server now. [byHand] says the person asked, so a failure is
  /// shown; one that wasn't asked for shows nothing.
  Future<void> check({bool byHand = false}) =>
      _checking ??= _check(byHand).whenComplete(() => _checking = null);

  Future<void> _check(bool byHand) async {
    final build = ref.read(currentBuildProvider);
    if (build == null) return;
    state = state.copyWith(checking: true, failed: false);
    AppVersionResponse response;
    try {
      final watchBuild = await ref.read(installedWatchBuildProvider)();
      response = await ref.read(appVersionFetchProvider)(
        platform: defaultTargetPlatform == TargetPlatform.iOS
            ? 'ios'
            : 'android',
        build: build,
        watchBuild: watchBuild,
      );
    } on Object {
      if (!ref.mounted) return;
      state = state.copyWith(checking: false, failed: byHand);
      return;
    }
    if (!ref.mounted) return;
    final store = ref.read(deviceStoreProvider);
    final answer = response.app;
    final app = _level(answer?.status);
    final minimum = answer?.minimumBuild;
    if (app == UpdateLevel.needed && minimum != null) {
      await store.setInt(DeviceKeys.updateNeededBelow, minimum);
    } else {
      await store.remove(DeviceKeys.updateNeededBelow);
    }
    final latest = answer?.latest;
    final watch = response.watch;
    final now = ref.read(clockProvider)();
    state = AppUpdateState(
      app: app,
      watch: watch == null ? UpdateLevel.upToDate : _level(watch.status),
      latestVersion: latest?.version,
      latestBuild: latest?.build,
      downloadUrl: answer?.downloadUrl,
      watchDownloadUrl: watch?.downloadUrl,
      checkedAt: now,
      dismissed: _dismissed(latest?.build, now),
    );
  }

  /// Closes the strip for the latest build, for [dismissFor] (FR-UPD-03).
  Future<void> dismiss() async {
    final until = ref.read(clockProvider)().add(dismissFor);
    state = state.copyWith(dismissed: true);
    await ref
        .read(deviceStoreProvider)
        .setString(
          DeviceKeys.updateDismissed,
          '${state.latestBuild ?? 0}|${until.toUtc().toIso8601String()}',
        );
  }

  /// Opens the phone app's download, or the watch app's when only the
  /// watch's is newer. False when nothing could open it: the link is then
  /// copied, to paste into a browser.
  Future<bool> download({bool watch = false}) async {
    final url = watch
        ? state.watchDownloadUrl ?? watchApkUrl
        : state.downloadUrl ?? phoneApkUrl;
    if (await ref.read(openDownloadProvider)(url)) return true;
    await Clipboard.setData(ClipboardData(text: url));
    return false;
  }

  bool _dismissed(int? latest, DateTime now) {
    final raw = ref
        .read(deviceStoreProvider)
        .getString(DeviceKeys.updateDismissed);
    if (raw == null || latest == null) return false;
    final parts = raw.split('|');
    if (parts.length != 2 || int.tryParse(parts[0]) != latest) return false;
    final until = DateTime.tryParse(parts[1]);
    return until != null && now.isBefore(until);
  }

  static UpdateLevel _level(AppUpdateAnswerStatus? status) => switch (status) {
    AppUpdateAnswerStatus.updateNeeded => UpdateLevel.needed,
    AppUpdateAnswerStatus.updateAvailable => UpdateLevel.available,
    _ => UpdateLevel.upToDate,
  };
}

/// Where the phone app is downloaded from (docs/SETUP.md §4), when the
/// server hasn't said.
const phoneApkUrl =
    'https://github.com/simon-neilson/relentless/releases/download/latest-android/relentless.apk';
