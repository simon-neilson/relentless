import 'dart:async';
import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/gradient_button.dart';
import 'log_date.dart';

enum FavouriteKind { meal, food, activity }

/// How a library food is measured, which says whether a tap can log it as
/// it is: one piece or serving can, a weight or a volume needs an amount.
enum FoodMeasure {
  grams('g'),
  millilitres('ml'),
  pieces(null),
  servings(null);

  const FoodMeasure(this.unit);

  /// The unit an amount is typed in; null for a count.
  final String? unit;

  /// Whether a tap needs an amount first: the server has no default for a
  /// weight or a volume (FR-FOOD-09).
  bool get needsAmount => unit != null;

  static FoodMeasure? of(FoodItemViewBasis? basis) => switch (basis) {
    FoodItemViewBasis.per100g => grams,
    FoodItemViewBasis.per100ml => millilitres,
    FoodItemViewBasis.perPiece => pieces,
    FoodItemViewBasis.perServing => servings,
    null => null,
  };
}

/// A library item shown as a one-tap chip (FR-FOOD-05, FR-ACT-04). A food
/// can carry an [amount], in its [measure]'s unit, when one was chosen.
class Favourite {
  const Favourite(this.kind, this.id, this.name, {this.measure, this.amount});

  final FavouriteKind kind;
  final String id;
  final String name;

  /// How a food is measured; null for a meal or an activity, or when not
  /// known (a favourite kept on the phone before this was).
  final FoodMeasure? measure;

  /// How much, for a food: grams, millilitres, or a count. Null logs one
  /// piece or serving.
  final num? amount;

  /// Whether a tap needs an amount before it can log.
  bool get needsAmount =>
      kind == FavouriteKind.food &&
      amount == null &&
      (measure?.needsAmount ?? false);

  /// This food in [amount] of its measure.
  Favourite withAmount(num amount) =>
      Favourite(kind, id, name, measure: measure, amount: amount);

  /// What its card says it logged: "250 ml latte", or just its name.
  String get described {
    final how = amount;
    if (how == null) return name;
    final figure = how == how.roundToDouble() ? '${how.round()}' : '$how';
    final unit = measure?.unit;
    return unit == null ? '$figure × $name' : '$figure $unit $name';
  }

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
        body: LogFoodRequest(
          occurredOn: on,
          time: time,
          quantity: amount,
          unit: amount == null ? null : measure?.unit,
        ),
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
      Favourite(
        FavouriteKind.food,
        food.id!,
        food.name ?? '',
        measure: FoodMeasure.of(food.basis),
      ),
  for (final activity in chips.activities ?? const <ActivityItemView>[])
    if (activity.id != null)
      Favourite(FavouriteKind.activity, activity.id!, activity.name ?? ''),
];

/// The favourites as a row of chips, scrolling sideways. A food measured by
/// weight or volume asks how much first; holding any food's chip does too.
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
          return GestureDetector(
            onLongPress: favourite.kind == FavouriteKind.food
                ? () => _tap(context, favourite, ask: true)
                : null,
            child: ActionChip(
              avatar: Icon(favourite.icon, size: 16),
              label: Text(favourite.name),
              onPressed: () => _tap(context, favourite, ask: false),
              backgroundColor: TokenColors.surfacePill,
              side: const BorderSide(color: TokenColors.borderGlass),
              shape: const StadiumBorder(),
            ),
          );
        },
      ),
    );
  }

  Future<void> _tap(
    BuildContext context,
    Favourite favourite, {
    required bool ask,
  }) async {
    if (!ask && !favourite.needsAmount) {
      onTap(favourite);
      return;
    }
    final amount = await askFoodAmount(context, favourite);
    if (amount != null) onTap(favourite.withAmount(amount));
  }
}

/// Asks how much of a library food to log; null when the sheet is closed.
Future<num?> askFoodAmount(BuildContext context, Favourite food) =>
    showAppSheet<num>(
      context: context,
      isScrollControlled: true,
      builder: (context) => FoodAmountSheet(food: food),
    );

/// How much of a library food to log: grams or millilitres for one measured
/// that way, otherwise how many pieces or servings.
class FoodAmountSheet extends StatefulWidget {
  const FoodAmountSheet({super.key, required this.food});

  final Favourite food;

  @override
  State<FoodAmountSheet> createState() => _FoodAmountSheetState();
}

class _FoodAmountSheetState extends State<FoodAmountSheet> {
  late final _amount = TextEditingController(
    text: widget.food.measure?.needsAmount ?? false ? '' : '1',
  );

  @override
  void dispose() {
    _amount.dispose();
    super.dispose();
  }

  num? get _value {
    final typed = num.tryParse(_amount.text.trim().replaceAll(',', '.'));
    return typed == null || typed <= 0 || typed > 100000 ? null : typed;
  }

  void _log() {
    final value = _value;
    if (value != null) Navigator.of(context).pop(value);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final measure = widget.food.measure;
    final label = switch (measure) {
      FoodMeasure.grams => l10n.logFoodAmountGrams,
      FoodMeasure.millilitres => l10n.logFoodAmountMillilitres,
      FoodMeasure.servings => l10n.logFoodAmountServings,
      _ => l10n.logFoodAmountPieces,
    };
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s20,
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(
                l10n.logFoodAmountTitle(widget.food.name),
                style: TokenText.title,
              ),
              const SizedBox(height: TokenSpace.s16),
              TextField(
                key: const ValueKey('foodAmount'),
                controller: _amount,
                autofocus: true,
                keyboardType: const TextInputType.numberWithOptions(
                  decimal: true,
                ),
                textInputAction: TextInputAction.done,
                onChanged: (_) => setState(() {}),
                onSubmitted: (_) => _log(),
                decoration: InputDecoration(
                  labelText: label,
                  suffixText: measure?.unit,
                ),
              ),
            ],
          ),
        ),
        BottomActionBar(
          child: GradientButton(
            label: l10n.logFoodAmountLog,
            onPressed: _value == null ? null : _log,
          ),
        ),
      ],
    );
  }
}
