import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/device_store.dart';
import 'rest_buzz.dart';

/// Settings → Watch (FR-WATCH-11). These are about this phone and its watch,
/// so they're kept on the phone, and sent to the watch with the session.
class WatchSettings {
  const WatchSettings({
    this.buzzOnWatch = true,
    this.heartRate = true,
    this.askEffort = false,
    this.keepScreenOn = false,
  });

  /// When a rest ends, the watch buzzes and the phone stays quiet, while the
  /// watch is being used for the session.
  final bool buzzOnWatch;

  /// A session that burns energy is recorded on the watch, for its heart
  /// rate and burn (FR-WATCH-08).
  final bool heartRate;

  /// "How hard was it?" after each set (FR-WATCH-06).
  final bool askEffort;

  /// The watch's screen stays on between sets; it turns off by default, to
  /// save battery (FR-WATCH-10).
  final bool keepScreenOn;

  WatchSettings copyWith({
    bool? buzzOnWatch,
    bool? heartRate,
    bool? askEffort,
    bool? keepScreenOn,
  }) => WatchSettings(
    buzzOnWatch: buzzOnWatch ?? this.buzzOnWatch,
    heartRate: heartRate ?? this.heartRate,
    askEffort: askEffort ?? this.askEffort,
    keepScreenOn: keepScreenOn ?? this.keepScreenOn,
  );

  /// As the watch reads them (`WatchSettings` in the watch's Protocol), with
  /// the phone's rest buzz for the watch to play.
  Map<String, Object?> toWatch(RestBuzzSettings buzz) => {
    'buzzOnWatch': buzzOnWatch,
    'heartRate': heartRate,
    'askEffort': askEffort,
    'keepScreenOn': keepScreenOn,
    'restPattern': (buzz.buzz ?? RestBuzz.twin).timings,
  };
}

final watchSettingsProvider =
    NotifierProvider<WatchSettingsController, WatchSettings>(
      WatchSettingsController.new,
    );

class WatchSettingsController extends Notifier<WatchSettings> {
  @override
  WatchSettings build() {
    final store = ref.watch(deviceStoreProvider);
    const defaults = WatchSettings();
    return WatchSettings(
      buzzOnWatch:
          store.getBool(DeviceKeys.watchBuzzOnWatch) ?? defaults.buzzOnWatch,
      heartRate: store.getBool(DeviceKeys.watchHeartRate) ?? defaults.heartRate,
      askEffort: store.getBool(DeviceKeys.watchAskEffort) ?? defaults.askEffort,
      keepScreenOn:
          store.getBool(DeviceKeys.watchKeepScreenOn) ?? defaults.keepScreenOn,
    );
  }

  Future<void> setBuzzOnWatch(bool on) =>
      _set(DeviceKeys.watchBuzzOnWatch, on, state.copyWith(buzzOnWatch: on));

  Future<void> setHeartRate(bool on) =>
      _set(DeviceKeys.watchHeartRate, on, state.copyWith(heartRate: on));

  Future<void> setAskEffort(bool on) =>
      _set(DeviceKeys.watchAskEffort, on, state.copyWith(askEffort: on));

  Future<void> setKeepScreenOn(bool on) =>
      _set(DeviceKeys.watchKeepScreenOn, on, state.copyWith(keepScreenOn: on));

  Future<void> _set(String key, bool on, WatchSettings next) async {
    state = next;
    await ref.read(deviceStoreProvider).setBool(key, on);
  }
}

/// The session the watch is being used for: the last one it sent an
/// operation for. Null until it sends one.
final watchInUseProvider = NotifierProvider<WatchInUse, String?>(
  WatchInUse.new,
);

class WatchInUse extends Notifier<String?> {
  @override
  String? build() => null;

  void using(String workoutId) => state = workoutId;
}

/// What the phone plays when a rest ends: the person's buzz, unless the
/// watch is being used for [workoutId] and buzzes instead (FR-WATCH-11).
RestBuzz? phoneRestBuzz({
  required RestBuzzSettings buzz,
  required WatchSettings watch,
  required bool linkOn,
  required String? watchInUse,
  required String? workoutId,
}) {
  final watchBuzzes =
      linkOn &&
      watch.buzzOnWatch &&
      workoutId != null &&
      watchInUse == workoutId;
  return watchBuzzes ? null : buzz.buzz;
}

/// Whether a watch is paired, whether the app is on it and in reach, and
/// whether it's the same version as the phone's (FR-WATCH-11). Nothing about
/// the watch itself, such as its name.
class WatchStatus {
  const WatchStatus({
    this.paired = false,
    this.installed = false,
    this.reachable = false,
    this.watchVersion,
    this.phoneVersion,
  });

  factory WatchStatus.fromMap(Map<Object?, Object?> map) => WatchStatus(
    paired: map['paired'] == true,
    installed: map['installed'] == true,
    reachable: map['reachable'] == true,
    watchVersion: (map['watchVersion'] as num?)?.toInt(),
    phoneVersion: (map['phoneVersion'] as num?)?.toInt(),
  );

  /// A watch is connected to this phone.
  final bool paired;

  /// The watch app is on a watch paired with this phone.
  final bool installed;

  /// The watch app can be reached now.
  final bool reachable;
  final int? watchVersion;
  final int? phoneVersion;

  /// The watch app is the phone's version, or its version isn't known yet.
  bool get upToDate =>
      watchVersion == null ||
      phoneVersion == null ||
      watchVersion! >= phoneVersion!;
}

/// The watch's status, asked of the phone's link (`WatchLink.kt`). Null on a
/// phone without Wear OS support.
final watchStatusProvider = FutureProvider.autoDispose<WatchStatus?>((
  ref,
) async {
  try {
    final map = await const MethodChannel('app.relentless/watch')
        .invokeMethod<Map<Object?, Object?>>('status');
    return map == null ? null : WatchStatus.fromMap(map);
  } on MissingPluginException {
    return null;
  } on PlatformException {
    return null;
  }
});

/// Where the watch app is downloaded from, to put on the watch (SPEC §8.9).
const watchApkUrl =
    'https://github.com/simon-neilson/relentless/releases/download/latest-android/relentless-watch.apk';
