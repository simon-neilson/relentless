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
/// can carry an [amount], in serves or in its [measure]'s unit, when one was
/// chosen.
class Favourite {
  const Favourite(
    this.kind,
    this.id,
    this.name, {
    this.measure,
    this.amount,
    this.serveSize,
    this.serveNote,
    this.inServes = false,
  });

  final FavouriteKind kind;
  final String id;
  final String name;

  /// How a food is measured; null for a meal or an activity, or when not
  /// known (a favourite kept on the phone before this was).
  final FoodMeasure? measure;

  /// How much, for a food: serves when [inServes], otherwise grams,
  /// millilitres, or a count. Null logs one piece, serving or serve.
  final num? amount;

  /// A food measured by weight or volume: its standard serve in its unit
  /// (D76). Null when it has none.
  final num? serveSize;

  /// What one serve, piece or serving is called, such as "1 cup".
  final String? serveNote;

  /// Whether [amount] is a number of serves rather than an amount in the
  /// food's unit.
  final bool inServes;

  /// Whether a food has a standard serve, so a tap asks how many (D76): one
  /// piece or serving of a food counted that way, or a set size of one
  /// measured by weight or volume.
  bool get hasServe =>
      kind == FavouriteKind.food &&
      (measure == FoodMeasure.pieces ||
          measure == FoodMeasure.servings ||
          (measure?.needsAmount == true && serveSize != null));

  /// Whether a tap needs an amount before it can log.
  bool get needsAmount =>
      kind == FavouriteKind.food &&
      amount == null &&
      (hasServe || (measure?.needsAmount ?? false));

  /// What one serve is, in words: "1 cup, 250 ml", "250 ml", "1 large".
  String get serveInWords {
    final size = serveSize;
    final unit = measure?.unit;
    return [
      if (serveNote case final note? when note.trim().isNotEmpty) note.trim(),
      if (size != null && unit != null) '${_figure(size)} $unit',
    ].join(', ');
  }

  /// This food in [amount] of serves, or of its measure.
  Favourite withAmount(num amount, {bool inServes = false}) => Favourite(
    kind,
    id,
    name,
    measure: measure,
    amount: amount,
    serveSize: serveSize,
    serveNote: serveNote,
    inServes: inServes,
  );

  /// What its card says it logged: "2 × latte", "250 ml latte", or its name.
  String get described {
    final how = amount;
    if (how == null) return name;
    final figure = _figure(how);
    final unit = inServes ? null : measure?.unit;
    if (unit == null) return how == 1 ? name : '$figure × $name';
    return '$figure $unit $name';
  }

  static String _figure(num n) =>
      n == n.roundToDouble() ? '${n.round()}' : '$n';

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
          // Serves of a food measured by weight or volume go as "serve", and
          // the server logs them as its weight or volume (D76).
          unit: amount == null
              ? null
              : inServes
              ? (measure?.unit == null ? null : 'serve')
              : measure?.unit,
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
        serveSize: food.serveSize,
        serveNote: food.servingNote,
      ),
  for (final activity in chips.activities ?? const <ActivityItemView>[])
    if (activity.id != null)
      Favourite(FavouriteKind.activity, activity.id!, activity.name ?? ''),
];

/// The favourites as a row of chips, scrolling sideways. A food measured by
/// weight or volume, or with a standard serve, asks how much or how many first;
/// holding any food's chip does too.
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
    if (amount == null) return;
    // One serve of a food counted in pieces or servings logs as a plain tap.
    if (amount.inServes &&
        amount.value == 1 &&
        favourite.measure?.unit == null) {
      onTap(favourite);
      return;
    }
    onTap(favourite.withAmount(amount.value, inServes: amount.inServes));
  }
}

/// How much of a food was chosen: a number of serves, or an amount in its
/// unit.
typedef FoodAmountChoice = ({num value, bool inServes});

/// Asks how much of a library food to log; null when the sheet is closed.
Future<FoodAmountChoice?> askFoodAmount(BuildContext context, Favourite food) =>
    showAppSheet<FoodAmountChoice>(
      context: context,
      isScrollControlled: true,
      builder: (context) => FoodAmountSheet(food: food),
    );

/// How much of a library food to log: how many serves, starting at 1, for a
/// food with a serve, with a switch to grams or millilitres for one measured
/// that way (D76); otherwise how much in its unit.
class FoodAmountSheet extends StatefulWidget {
  const FoodAmountSheet({super.key, required this.food});

  final Favourite food;

  @override
  State<FoodAmountSheet> createState() => _FoodAmountSheetState();
}

class _FoodAmountSheetState extends State<FoodAmountSheet> {
  late bool _inServes = widget.food.hasServe;
  late final _amount = TextEditingController(text: _inServes ? '1' : '');

  @override
  void dispose() {
    _amount.dispose();
    super.dispose();
  }

  num? get _value {
    final typed = num.tryParse(_amount.text.trim().replaceAll(',', '.'));
    final most = _inServes ? 100 : 100000;
    return typed == null || typed <= 0 || typed > most ? null : typed;
  }

  void _log() {
    final value = _value;
    if (value != null) {
      Navigator.of(context).pop((value: value, inServes: _inServes));
    }
  }

  void _switch(bool inServes) => setState(() {
    _inServes = inServes;
    _amount.text = inServes ? '1' : '';
  });

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final food = widget.food;
    final measure = food.measure;
    final unit = measure?.unit;
    final label = _inServes
        ? l10n.logFoodAmountServes
        : switch (measure) {
            FoodMeasure.grams => l10n.logFoodAmountGrams,
            FoodMeasure.millilitres => l10n.logFoodAmountMillilitres,
            FoodMeasure.servings => l10n.logFoodAmountServings,
            _ => l10n.logFoodAmountPieces,
          };
    final serve = food.serveInWords;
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
                _inServes
                    ? l10n.logFoodHowManyTitle(food.name)
                    : l10n.logFoodAmountTitle(food.name),
                style: TokenText.title,
              ),
              if (food.hasServe && unit != null) ...[
                const SizedBox(height: TokenSpace.s12),
                SegmentedButton<bool>(
                  key: const ValueKey('foodAmountIn'),
                  segments: [
                    ButtonSegment(
                      value: true,
                      label: Text(l10n.logFoodAmountInServes),
                    ),
                    ButtonSegment(value: false, label: Text(unit)),
                  ],
                  selected: {_inServes},
                  showSelectedIcon: false,
                  onSelectionChanged: (choice) => _switch(choice.single),
                ),
              ],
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
                  suffixText: _inServes
                      ? (serve.isEmpty ? null : '× $serve')
                      : unit,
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
