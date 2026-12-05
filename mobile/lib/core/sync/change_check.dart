import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../features/log/day_data.dart';
import '../../features/log/favourites.dart';
import '../../features/log/library_screen.dart';
import '../../features/log/log_settings.dart';
import '../../features/settings/structure/catalog_settings.dart';
import '../../features/today/goals_data.dart';
import '../../features/train/live_session.dart';
import '../../features/train/plate_settings.dart';
import '../../features/train/training_providers.dart';
import '../clock.dart';
import '../device_store.dart';

/// Asks the server what changed since the phone last looked (FR-SYNC-03),
/// and reloads only what that touches: another phone, the web or the watch
/// may have changed it. The cursor is the server's per-person change
/// counter, kept on the phone; signing out forgets it.
///
/// The [SyncRunner] calls [check] when the app opens, comes back to the
/// front or reconnects, and once its queues are empty: a check while
/// changes wait would show the server's copy over them. The check carries
/// kinds and ids only, never contents; what it touches is read again the
/// usual way.
final changeCheckProvider = NotifierProvider<ChangeCheck, DateTime?>(
  ChangeCheck.new,
);

class ChangeCheck extends Notifier<DateTime?> {
  /// Opening and coming back to the front close together ask once.
  static const quietFor = Duration(seconds: 30);

  /// Pages read in one check before it gives up and reloads everything.
  static const maxPages = 20;

  Future<void>? _running;

  /// When the last check finished.
  @override
  DateTime? build() => null;

  /// Asks what changed and reloads it. With [now], asks even if a check
  /// finished moments ago: after the phone's own changes have gone, say.
  /// Safe to call any time; a call while one runs joins it. A failure
  /// changes nothing: the next check asks from the same cursor.
  Future<void> check({bool now = false}) {
    final last = state;
    final clock = ref.read(clockProvider)();
    if (!now && last != null && clock.difference(last) < quietFor) {
      return Future.value();
    }
    return _running ??= _check().whenComplete(() => _running = null);
  }

  Future<void> _check() async {
    final store = ref.read(deviceStoreProvider);
    final from = store.getInt(DeviceKeys.syncCursor);
    final _Answer answer;
    try {
      answer = await _ask(from);
    } on Object {
      return;
    }
    final cursor = answer.cursor;
    if (cursor == null || !ref.mounted) return;
    await store.setInt(DeviceKeys.syncCursor, cursor);
    if (!ref.mounted) return;
    state = ref.read(clockProvider)();
    // No cursor before: the screens have just read what's there, so
    // there's nothing to catch up on, only where to start from.
    if (from == null) return;
    if (answer.reset) {
      await _reloadEverything();
    } else if (answer.touched.isNotEmpty) {
      await _reload(answer.touched);
    }
  }

  /// Reads the changes since [from], page by page. Without [from], only
  /// where to start.
  Future<_Answer> _ask(int? from) async {
    final changes = ref.read(apiProvider).changes;
    final touched = <RecordChange>[];
    var cursor = from;
    for (var page = 0; ; page++) {
      final answer = await changes.getSyncChanges(since: cursor);
      if (cursor == null) {
        return (cursor: answer.cursor, reset: false, touched: touched);
      }
      if (answer.reset || page == maxPages) {
        return (cursor: answer.cursor, reset: true, touched: touched);
      }
      touched.addAll(answer.changes);
      cursor = answer.cursor;
      if (!answer.more) {
        return (cursor: cursor, reset: false, touched: touched);
      }
    }
  }

  Future<void> _reload(List<RecordChange> touched) async {
    final kinds = {for (final change in touched) change.kind};
    ref.read(entriesChangedProvider.notifier).changed();
    if (kinds.any(goalKinds.contains)) {
      ref.read(goalsChangedProvider.notifier).changed();
    }
    if (kinds.contains('setting')) _reloadSettings();
    if (kinds.any(libraryKinds.contains)) _reloadLibrary();
    if (!kinds.any(trainingKinds.contains)) return;
    ref.invalidate(nextSessionProvider);
    final live = ref.read(liveSessionProvider.notifier);
    final id = ref.read(liveSessionProvider).view?['id'];
    if (id is! String) return;
    final mine = touched.where(
      (c) => trainingKinds.contains(c.kind) && (c.id == id || c.parentId == id),
    );
    if (mine.isEmpty) return;
    final deleted = mine.any((c) => c.kind == 'session' && c.deleted);
    await live.changedElsewhere(id, deleted: deleted);
  }

  /// The phone was away longer than the server keeps deletes, or the
  /// cursor no longer makes sense: everything shown is read again.
  Future<void> _reloadEverything() async {
    ref.read(entriesChangedProvider.notifier).changed();
    ref.read(goalsChangedProvider.notifier).changed();
    _reloadSettings();
    _reloadLibrary();
    ref.invalidate(nextSessionProvider);
    if (ref.read(liveSessionProvider).view?['id'] case final String id) {
      await ref.read(liveSessionProvider.notifier).changedElsewhere(id);
    }
  }

  void _reloadSettings() {
    ref
      ..invalidate(logSettingsProvider)
      ..invalidate(catalogSettingsProvider)
      ..invalidate(trainingSettingsProvider)
      ..invalidate(plateSettingsProvider);
  }

  /// Foods, meals and activities saved to the library, and the chips made
  /// from them.
  void _reloadLibrary() {
    ref
      ..invalidate(libraryFoodsProvider)
      ..invalidate(libraryMealsProvider)
      ..invalidate(libraryActivitiesProvider)
      ..invalidate(librarySuggestionsProvider)
      ..invalidate(favouritesProvider);
  }

  /// Kinds for library items.
  static const libraryKinds = {'foodItem', 'meal', 'activityItem'};

  /// Kinds the feed names (the server's `sync_change.kind`) for gym
  /// sessions and what's planned.
  static const trainingKinds = {
    'session',
    'sessionExercise',
    'set',
    'block',
    'sessionTemplate',
  };

  /// Kinds for goals and their parts.
  static const goalKinds = {'goal', 'milestone', 'goalPlan', 'goalPause'};
}

typedef _Answer = ({int? cursor, bool reset, List<RecordChange> touched});
