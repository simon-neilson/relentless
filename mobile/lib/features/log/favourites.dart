import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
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

  /// Logs it on [day] directly, with no AI call (FR-FOOD-09).
  Future<EntryChangeResult> log(RelentlessApi api, DateTime day) {
    final on = isoDate(day);
    return switch (kind) {
      FavouriteKind.food => api.library2.postLibraryFoodsByIdLog(
        id: id,
        body: LogFoodRequest(occurredOn: on),
      ),
      FavouriteKind.meal => api.library2.postLibraryMealsByIdLog(
        id: id,
        body: LogMealRequest(occurredOn: on),
      ),
      FavouriteKind.activity => api.library2.postLibraryActivitiesByIdLog(
        id: id,
        body: LogActivityRequest(occurredOn: on),
      ),
    };
  }
}

/// The favourites, in the order the library ranks them (how often and when
/// you have them): meals first, then foods, then activities. Empty if they
/// can't be loaded; the composer works without them.
final favouritesProvider = FutureProvider<List<Favourite>>((ref) async {
  try {
    final chips = await ref.watch(apiProvider).library2.getLibraryChips();
    return [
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
  } on Object {
    return const [];
  }
});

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
