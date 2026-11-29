import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';

/// Counts changes to entries made anywhere in the app: a save, an edit, an
/// undo or a revert. The day and history screens watch it, so they reload.
final entriesChangedProvider = NotifierProvider<EntriesChanged, int>(
  EntriesChanged.new,
);

class EntriesChanged extends Notifier<int> {
  @override
  int build() => 0;

  void changed() => state++;
}

/// The day the day view is showing, as you swipe; null when it's closed.
/// The type-or-talk sheet sends it as screen context (FR-NLI-04).
final shownDayProvider = NotifierProvider<ShownDay, DateTime?>(ShownDay.new);

class ShownDay extends Notifier<DateTime?> {
  @override
  DateTime? build() => null;

  void show(DateTime? day) {
    // The day view tells it after a frame, by which time the app may be gone.
    if (ref.mounted) state = day;
  }
}

/// A day and everything logged on it (`GET /days/{date}`).
final dayProvider = FutureProvider.autoDispose.family<DayView, String>((
  ref,
  date,
) {
  ref.watch(entriesChangedProvider);
  return ref.watch(apiProvider).entries.getDaysByDate(date: date);
}, retry: (_, _) => null);

/// The day's deleted entries, which can be restored (FR-HIST-02).
final deletedEntriesProvider = FutureProvider.autoDispose
    .family<List<Entry>, String>((ref, date) async {
      ref.watch(entriesChangedProvider);
      final response = await ref
          .watch(apiProvider)
          .entries
          .getEntries(from: date, to: date, includeDeleted: true);
      return [
        for (final entry in response.entries ?? const <Entry>[])
          if (entry.deleted == true) entry,
      ];
    }, retry: (_, _) => null);

/// The changes to a day, newest first (`GET /history`, FR-HIST-01).
final dayHistoryProvider = FutureProvider.autoDispose
    .family<List<ChangesetView>, String>((ref, date) async {
      ref.watch(entriesChangedProvider);
      final response = await ref
          .watch(apiProvider)
          .history
          .getHistory(from: date, to: date);
      return response.changesets ?? const [];
    }, retry: (_, _) => null);
