import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/view_cache.dart';

/// Where the phone keeps its copy of the menu.
const _cacheKey = 'sessions.menu';

/// Your categories in the menu, in order, each with its main type
/// (FR-TRN-46). The phone keeps a copy, so the bar is right at once and
/// offline. Names and icons are your data, never the app's.
final sessionMenuProvider = StreamProvider.autoDispose<SessionMenuView>((ref) {
  final api = ref.watch(apiProvider).sessionCategories;
  return cachedThenFresh(
    ref,
    _cacheKey,
    fetch: api.getSessionCategoriesMenu,
    encode: (value) => value.toJson(),
    decode: (json) => SessionMenuView.fromJson((json! as Map).cast()),
  );
}, retry: (_, _) => null);

/// The categories in the menu as last known; none until it has loaded.
final sessionMenuItemsProvider = Provider.autoDispose<List<SessionMenuItem>>(
  (ref) => ref.watch(sessionMenuProvider).value?.categories ?? const [],
);

/// The categories that keep a button in the bottom bar, and the rest, which
/// More lists. Up to two keep one each; with three or more, the first keeps
/// one and More takes the next slot, so the bar never has more than six.
///
/// A manager's People takes one of the two slots (FR-SHR-06): then one
/// category keeps its button, and with two or more, More lists them all.
({List<SessionMenuItem> buttons, List<SessionMenuItem> more}) splitMenu(
  List<SessionMenuItem> items, {
  int slots = 2,
}) => items.length <= slots
    ? (buttons: items, more: const [])
    : slots < 2
    ? (buttons: const [], more: items)
    : (buttons: items.take(1).toList(), more: items.skip(1).toList());

/// The category the session screen shows, chosen from the bar or More. Null
/// until one is chosen, when it shows the first in the menu.
final trainCategoryProvider = NotifierProvider<TrainCategory, String?>(
  TrainCategory.new,
);

class TrainCategory extends Notifier<String?> {
  @override
  String? build() => null;

  void show(String? categoryId) => state = categoryId;
}

/// The menu item the session screen is showing: the one chosen, else the
/// first in the menu. Null with an empty menu.
final shownMenuItemProvider = Provider.autoDispose<SessionMenuItem?>((ref) {
  final items = ref.watch(sessionMenuItemsProvider);
  final chosen = ref.watch(trainCategoryProvider);
  return items.where((item) => item.categoryId == chosen).firstOrNull ??
      items.firstOrNull;
});

/// Changes to the menu: each sets the whole of it, in order (FR-TRN-46).
final sessionMenuWritesProvider = Provider<SessionMenuWrites>(
  SessionMenuWrites.new,
);

class SessionMenuWrites {
  SessionMenuWrites(this._ref);

  final Ref _ref;

  /// Sets the menu to [entries], in order; every category left out is taken
  /// out of it. Keeps the server's answer as the phone's copy.
  Future<SessionMenuView> arrange(List<SessionMenuEntry> entries) async {
    final view = await _ref
        .read(apiProvider)
        .sessionCategories
        .putSessionCategoriesMenu(
          body: ArrangeSessionMenuRequest(categories: entries),
        );
    await _ref
        .read(viewCacheProvider)
        .write(_cacheKey, jsonEncode(view.toJson()));
    _ref.invalidate(sessionMenuProvider);
    return view;
  }

  /// The menu as [items] stand, to change and send back.
  static List<SessionMenuEntry> entriesOf(List<SessionMenuItem> items) => [
    for (final item in items)
      if (item.categoryId case final id?)
        SessionMenuEntry(categoryId: id, mainTypeId: item.mainTypeId),
  ];
}
