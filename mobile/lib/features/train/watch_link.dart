import 'dart:async';
import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../core/device_store.dart';
import 'effort.dart';
import 'live_session.dart';
import 'rest_buzz.dart';
import '../reminders/reminders.dart';
import 'block_grid_screen.dart';
import 'session_kinds_providers.dart';
import 'training_providers.dart';
import 'watch_messages.dart';
import 'watch_ops.dart';
import 'watch_settings.dart';
import '../update/app_update.dart';

export 'watch_messages.dart';
export 'watch_ops.dart';

/// Whether the phone's link to the watch is on (`watch.enabled`,
/// FR-WATCH-12): off until the watch app's slices are done. The phone keeps a
/// copy, so the link is right before the server answers.
final watchEnabledProvider = NotifierProvider<WatchEnabledController, bool>(
  WatchEnabledController.new,
);

class WatchEnabledController extends Notifier<bool> {
  static const key = 'watch.enabled';

  @override
  bool build() {
    try {
      return ref.read(deviceStoreProvider).getBool(DeviceKeys.watchEnabled) ??
          false;
    } on Object {
      return false;
    }
  }

  /// Fetches the setting from the server.
  Future<void> sync() async {
    final response = await ref.read(apiProvider).settings.getSettings();
    final value = response.settings
        ?.where((setting) => setting.key == key)
        .firstOrNull
        ?.value;
    final on = value is bool ? value : state;
    await ref.read(deviceStoreProvider).setBool(DeviceKeys.watchEnabled, on);
    state = on;
  }
}

/// The phone's side of the link (SPEC §8.9): a small Kotlin service
/// (`WatchLink.kt`) passes the watch's operations here over a platform
/// channel, and this sends the session back whenever the phone's view of it
/// changes. Only while `watch.enabled` is on.
final watchLinkProvider = Provider<WatchLink>((ref) {
  final link = WatchLink(ref);
  ref.onDispose(link.dispose);
  return link;
});

class WatchLink {
  WatchLink(this._ref) {
    _ref.listen(watchEnabledProvider, (_, on) => _switch(on));
    _switch(_ref.read(watchEnabledProvider));
  }

  static const channel = MethodChannel('app.relentless/watch');

  /// The session is sent at most this often: a tap changes it several times.
  static const settle = Duration(milliseconds: 300);

  final Ref _ref;
  late final WatchOps _ops = WatchOps(_ref);
  ProviderSubscription<LiveSessionState>? _session;
  List<ProviderSubscription<Object?>> _startSources = const [];
  Timer? _pending;
  String? _sent;
  bool _on = false;

  void _switch(bool on) {
    if (on == _on) return;
    _on = on;
    if (!on) {
      _session?.close();
      _session = null;
      for (final s in _startSources) {
        s.close();
      }
      _startSources = const [];
      _pending?.cancel();
      channel.setMethodCallHandler(null);
      return;
    }
    channel.setMethodCallHandler(_receive);
    _session = _ref.listen(
      liveSessionProvider,
      (_, _) => _schedule(),
      fireImmediately: true,
    );
    // What can be started from the watch, kept up to date (FR-WATCH-02).
    _startSources = [
      _ref.listen(nextSessionProvider, (_, _) => _schedule()),
      _ref.listen(blockGridProvider, (_, _) => _schedule()),
      _ref.listen(sessionCategoriesProvider, (_, _) => _schedule()),
      _ref.listen(watchSettingsProvider, (_, _) => _schedule()),
      _ref.listen(restBuzzProvider, (_, _) => _schedule()),
      _ref.listen(
        appUpdateProvider.select((u) => u.watchNotice),
        (_, _) => _schedule(),
      ),
    ];
  }

  Future<Object?> _receive(MethodCall call) async {
    if (call.method != 'op' || call.arguments is! String) return null;
    try {
      final op = (jsonDecode(call.arguments as String) as Map)
          .cast<String, Object?>();
      return jsonEncode(await _ops.apply(op));
    } on Object catch (error) {
      // The watch keeps the operation and sends it again (FR-WATCH-09).
      debugPrint('Watch operation not applied: ${error.runtimeType}');
      return null;
    }
  }

  void _schedule() {
    _pending?.cancel();
    _pending = Timer(settle, _send);
  }

  Future<void> _send() async {
    final item = jsonEncode(
      watchSessionItem(
        _ref.read(liveSessionProvider),
        effortScale: _ref.read(effortScaleProvider),
        buzz: _ref.read(restBuzzProvider),
        settings: _ref.read(watchSettingsProvider),
        applied: _ops.answered,
        burns: _burns(),
        start: watchStartList(
          next: _ref.read(nextSessionProvider).value,
          grid: _ref.read(blockGridProvider).value,
          categories: _ref.read(sessionCategoriesProvider).value ?? const [],
          quickName: _ref.read(reminderStringsProvider).trainQuickWorkoutName,
        ),
        update: _ref.read(appUpdateProvider).watchNotice,
      ),
    );
    if (item == _sent) return;
    try {
      await channel.invokeMethod<void>('session', item);
      _sent = item;
    } on MissingPluginException {
      // No watch support on this platform.
    } on PlatformException {
      // Sent again with the next change.
    }
  }

  /// Whether the running session's type burns energy (FR-TRN-41): a type
  /// not known yet counts as one that does, as on the server.
  bool _burns() {
    final typeId = _ref.read(liveSessionProvider).workout?.sessionTypeId;
    final categories = _ref.read(sessionCategoriesProvider).value ?? const [];
    return kindOf(categories, typeId)?.type.burnsEnergy != false;
  }

  void dispose() {
    _pending?.cancel();
    _session?.close();
    for (final s in _startSources) {
      s.close();
    }
    if (_on) channel.setMethodCallHandler(null);
  }
}
