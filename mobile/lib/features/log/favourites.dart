import 'dart:async';
import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';
import '../../theme/tokens.g.dart';
import 'log_date.dart';

enum FavouriteKind { meal, food, activity }

/// A library item shown as a one-tap chip (FR-FOOD-05, FR-ACT-04).
class Favourite {
  const Favourite(this.kind, this.id, this.name);

  final FavouriteKind kind;
  final String id;
  final String name;

  IconData get icon => switch (kind) {
    FavouriteKind.meal => LucideIcons.utensils,
    FavouriteKind.food => LucideIcons.star,
    FavouriteKind.activity => LucideIcons.activity,
  };

  /// Logs it on [day] directly, with no AI call (FR-FOOD-09). One tapped
  /// offline carries its [idempotencyKey], so sending it twice logs it once,
  /// and the [time] it was tapped (NFR-UX-06).
  Future<EntryChangeResult> log(
    RelentlessApi api,
    DateTime day, {
    String? idempotencyKey,
    String? time,
  }) {
    final on = isoDate(day);
    return switch (kind) {
      FavouriteKind.food => api.library2.postLibraryFoodsByIdLog(
        id: id,
        idempotencyKey: idempotencyKey,
        body: LogFoodRequest(occurredOn: on, time: time),
      ),
      FavouriteKind.meal => api.library2.postLibraryMealsByIdLog(
        id: id,
        idempotencyKey: idempotencyKey,
        body: LogMealRequest(occurredOn: on, time: time),
      ),
      FavouriteKind.activity => api.library2.postLibraryActivitiesByIdLog(
        id: id,
        idempotencyKey: idempotencyKey,
        body: LogActivityRequest(occurredOn: on, time: time),
      ),
    };
  }
}

/// The favourites, in the order the library ranks them (how often and when
/// you have them): meals first, then foods, then activities. Empty if they
/// can't be loaded; the composer works without them.
final favouritesProvider = FutureProvider<List<Favourite>>((ref) async {
  final store = ref.read(deviceStoreProvider);
  try {
    final chips = await ref.watch(apiProvider).library2.getLibraryChips();
    // Kept on the phone, so they still work offline (NFR-UX-06).
    unawaited(
      store.setString(DeviceKeys.favourites, jsonEncode(chips.toJson())),
    );
    return _favourites(chips);
  } on Object {
    final kept = store.getString(DeviceKeys.favourites);
    if (kept == null) return const [];
    try {
      return _favourites(
        ChipsResponse.fromJson((jsonDecode(kept) as Map).cast()),
      );
    } on Object {
      return const [];
    }
  }
});

List<Favourite> _favourites(ChipsResponse chips) => [
  for (final meal in chips.meals ?? const <MealTemplateView>[])
    if (meal.id != null)
      Favourite(FavouriteKind.meal, meal.id!, meal.name ?? ''),
  for (final food in chips.foods ?? const <FoodItemView>[])
    if (food.id != null)
      Favourite(FavouriteKind.food, food.id!, food.name ?? ''),
  for (final activity in chips.activities ?? const <ActivityItemView>[])
    if (activity.id != null)
      Favourite(FavouriteKind.activity, activity.id!, activity.name ?? ''),
];

/// The favourites as a row of chips, scrolling sideways.
class FavouritesRow extends ConsumerWidget {
  const FavouritesRow({super.key, required this.onTap});

  final ValueChanged<Favourite> onTap;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final favourites = ref.watch(favouritesProvider).value ?? const [];
    if (favourites.isEmpty) return const SizedBox.shrink();
    return SizedBox(
      height: TokenLayout.minTouchTarget,
      child: ListView.separated(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(
          horizontal: TokenLayout.screenPaddingX,
        ),
        itemCount: favourites.length,
        separatorBuilder: (_, _) => const SizedBox(width: TokenSpace.s8),
        itemBuilder: (context, index) {
          final favourite = favourites[index];
          return ActionChip(
            avatar: Icon(favourite.icon, size: 16),
            label: Text(favourite.name),
            onPressed: () => onTap(favourite),
            backgroundColor: TokenColors.surfacePill,
            side: const BorderSide(color: TokenColors.borderGlass),
            shape: const StadiumBorder(),
          );
        },
      ),
    );
  }
}
