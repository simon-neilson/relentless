import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/device_store.dart';

/// The vibration patterns to choose from for the end of a rest (FR-TRN-10).
///
/// [timings] alternate off and on, in milliseconds, starting with a pause, as
/// Android's waveforms do. Each pattern stays under about a second and a half,
/// so it ends before the next set starts.
enum RestBuzz {
  twin([0, 350, 150, 350]),
  long([0, 900]),
  triple([0, 200, 120, 200, 120, 200]),
  heartbeat([0, 120, 100, 120, 350, 500]),
  rising([0, 150, 150, 250, 150, 450]);

  const RestBuzz(this.timings);

  final List<int> timings;

  static RestBuzz parse(String? name) =>
      values.where((b) => b.name == name).firstOrNull ?? RestBuzz.twin;
}

/// Whether the phone vibrates when a rest ends, and how. Kept on the phone,
/// since it's about this phone and must work offline and with the app in the
/// background.
class RestBuzzSettings {
  const RestBuzzSettings({this.vibrate = true, this.pattern = RestBuzz.twin});

  final bool vibrate;
  final RestBuzz pattern;

  /// The pattern to play, or null for no vibration.
  RestBuzz? get buzz => vibrate ? pattern : null;
}

final restBuzzProvider = NotifierProvider<RestBuzzController, RestBuzzSettings>(
  RestBuzzController.new,
);

class RestBuzzController extends Notifier<RestBuzzSettings> {
  @override
  RestBuzzSettings build() {
    final store = ref.watch(deviceStoreProvider);
    return RestBuzzSettings(
      vibrate: store.getBool(DeviceKeys.restVibrate) ?? true,
      pattern: RestBuzz.parse(store.getString(DeviceKeys.restBuzz)),
    );
  }

  Future<void> setVibrate(bool on) async {
    state = RestBuzzSettings(vibrate: on, pattern: state.pattern);
    await ref.read(deviceStoreProvider).setBool(DeviceKeys.restVibrate, on);
  }

  Future<void> setPattern(RestBuzz pattern) async {
    state = RestBuzzSettings(vibrate: state.vibrate, pattern: pattern);
    await ref
        .read(deviceStoreProvider)
        .setString(DeviceKeys.restBuzz, pattern.name);
  }
}
