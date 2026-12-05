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
import 'day_data.dart';
import 'log_chat.dart';
import 'log_date.dart';
import 'measurement_value_sheet.dart';

enum FavouriteKind { meal, food, activity, measurement }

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
/// chosen. A measurement logged often gets one too: its [id] is the type's
/// key, and a tap asks for the number, in its [unit], with the [last] one
/// filled in.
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
    this.unit,
    this.last,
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

  /// A measurement's unit, which its [amount] is in.
  final String? unit;

  /// A measurement's latest value, to start from.
  final num? last;

  /// Whether a food has a standard serve, so a tap asks how many (D76): one
  /// piece or serving of a food counted that way, or a set size of one
  /// measured by weight or volume.
  bool get hasServe =>
      kind == FavouriteKind.food &&
      (measure == FoodMeasure.pieces ||
          measure == FoodMeasure.servings ||
          (measure?.needsAmount == true && serveSize != null));

  /// Whether a tap needs an amount before it can log: a food measured by
  /// weight or volume with no serve yet, whose first amount becomes its serve.
  bool get needsAmount =>
      (kind == FavouriteKind.measurement && amount == null) ||
      kind == FavouriteKind.food &&
          amount == null &&
          !hasServe &&
          (measure?.needsAmount ?? false);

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
    unit: unit,
    last: last,
  );

  /// What its card says it logged: "2 × latte", "250 ml latte", or its name.
  String get described {
    final how = amount;
    if (how == null) return name;
    final figure = _figure(how);
    if (kind == FavouriteKind.measurement) {
      return '$figure ${unit ?? ''} $name';
    }
    final inUnit = inServes ? null : measure?.unit;
    if (inUnit == null) return how == 1 ? name : '$figure × $name';
    return '$figure $inUnit $name';
  }

  static String _figure(num n) =>
      n == n.roundToDouble() ? '${n.round()}' : '$n';

  IconData get icon => switch (kind) {
    FavouriteKind.meal => LucideIcons.utensils,
    FavouriteKind.food => LucideIcons.star,
    FavouriteKind.activity => LucideIcons.activity,
    FavouriteKind.measurement => LucideIcons.ruler,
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
      // A tap adds a serve to the day's entry of the food; an amount sets the
      // day's entry to it. Serves of a food measured by weight or volume go
      // as "serve", and the server logs them as its weight or volume (D76).
      FavouriteKind.food when amount == null =>
        api.library2.postLibraryFoodsByIdTap(
          id: id,
          idempotencyKey: idempotencyKey,
          body: LogFoodRequest(occurredOn: on, time: time),
        ),
      FavouriteKind.food => api.library2.putLibraryFoodsByIdDay(
        id: id,
        idempotencyKey: idempotencyKey,
        body: LogFoodRequest(
          occurredOn: on,
          time: time,
          quantity: amount,
          unit: inServes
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
      FavouriteKind.measurement => api.entries.postEntries(
        idempotencyKey: idempotencyKey,
        body: LogEntriesRequest(
          entries: [
            EntryInput(
              kind: EntryInputKind.measurement,
              occurredOn: on,
              time: time,
              provenance: EntryInputProvenance.precise,
              measurement: EntryInputMeasurement(
                typeKey: id,
                value: amount,
                unit: unit,
              ),
            ),
          ],
        ),
      ),
    };
  }
}

/// The favourites, in the order the library ranks them (how often and when
/// you have them): measurements you log often first, then meals, foods and
/// activities. Empty if they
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
        // Kept before measurements had chips, it has none.
        ChipsResponse.fromJson({
          'measurements': const <Object?>[],
          ...(jsonDecode(kept) as Map).cast<String, Object?>(),
        }),
      );
    } on Object {
      return const [];
    }
  }
});

/// Each library food's entry on a day, by food id, for the chips' counts
/// (D76). Empty when it can't be loaded; it follows every change to entries.
final foodsOnDayProvider =
    FutureProvider.family<Map<String, FoodOnDay>, String>((ref, date) async {
      ref.watch(entriesChangedProvider);
      try {
        final day = await ref
            .watch(apiProvider)
            .library2
            .getLibraryFoodsDay(date: date);
        return {
          for (final food in day.foods)
            if (food.foodItemId != null) food.foodItemId!: food,
        };
      } on Object {
        return const {};
      }
    });

List<Favourite> _favourites(ChipsResponse chips) => [
  for (final measure in chips.measurements)
    if (measure.typeKey != null)
      Favourite(
        FavouriteKind.measurement,
        measure.typeKey!,
        measure.label ?? '',
        unit: measure.unit,
        last: measure.last,
      ),
  for (final meal in chips.meals)
    if (meal.id != null)
      Favourite(FavouriteKind.meal, meal.id!, meal.name ?? ''),
  for (final food in chips.foods)
    if (food.id != null)
      Favourite(
        FavouriteKind.food,
        food.id!,
        food.name ?? '',
        measure: FoodMeasure.of(food.basis),
        serveSize: food.serveSize,
        serveNote: food.servingNote,
      ),
  for (final activity in chips.activities)
    if (activity.id != null)
      Favourite(FavouriteKind.activity, activity.id!, activity.name ?? ''),
];

/// The favourites as a row of chips, scrolling sideways (D76). A tap on a
/// food adds a serve to the day's entry of it, and the chip shows the day's
/// count ("2 today") for a few seconds, then goes back to its name (Simon,
/// 5 Dec 2026); a long press opens its amount for the day, to set or delete.
/// A food measured by weight or volume with no serve yet asks how much first.
class FavouritesRow extends ConsumerStatefulWidget {
  const FavouritesRow({super.key, required this.onTap});

  final ValueChanged<Favourite> onTap;

  /// How long a chip shows the day's count after a tap.
  static const countShownFor = Duration(seconds: 4);

  @override
  ConsumerState<FavouritesRow> createState() => _FavouritesRowState();
}

class _FavouritesRowState extends ConsumerState<FavouritesRow> {
  /// The food whose count shows, for a few seconds after it was tapped.
  String? _counting;
  Timer? _hide;

  ValueChanged<Favourite> get onTap => widget.onTap;

  void _tapped(Favourite favourite) {
    _hide?.cancel();
    setState(() => _counting = favourite.id);
    _hide = Timer(FavouritesRow.countShownFor, () {
      if (mounted) setState(() => _counting = null);
    });
  }

  @override
  void dispose() {
    _hide?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final favourites = ref.watch(favouritesProvider).value ?? const [];
    if (favourites.isEmpty) return const SizedBox.shrink();
    final day = ref.watch(logDateProvider);
    final onDay = ref.watch(foodsOnDayProvider(isoDate(day))).value ?? const {};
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
          final entry = favourite.kind == FavouriteKind.food
              ? onDay[favourite.id]
              : null;
          final count = _counting == favourite.id ? entry?.serves : null;
          return GestureDetector(
            onLongPress: favourite.kind == FavouriteKind.food
                ? () => _set(context, ref, favourite, entry)
                : null,
            child: ActionChip(
              key: ValueKey('favourite-${favourite.id}'),
              avatar: Icon(favourite.icon, size: 16),
              label: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  Text(favourite.name),
                  if (count != null && count > 0) ...[
                    const SizedBox(width: TokenSpace.s4),
                    _Count(count, key: const ValueKey('favouriteCount')),
                  ],
                ],
              ),
              onPressed: () {
                if (favourite.needsAmount && entry == null) {
                  _set(context, ref, favourite, entry);
                  return;
                }
                if (favourite.kind == FavouriteKind.food) _tapped(favourite);
                onTap(favourite);
              },
              backgroundColor: TokenColors.surfacePill,
              side: BorderSide(
                color: count != null && count > 0
                    ? TokenColors.accentLight
                    : TokenColors.borderGlass,
              ),
              shape: const StadiumBorder(),
            ),
          );
        },
      ),
    );
  }

  Future<void> _set(
    BuildContext context,
    WidgetRef ref,
    Favourite favourite,
    FoodOnDay? entry,
  ) async {
    if (favourite.kind == FavouriteKind.measurement) {
      final value = await askMeasurementValue(context, favourite);
      if (value != null) onTap(favourite.withAmount(value));
      return;
    }
    final deleted = AppLocalizations.of(context).logFoodDeleted(favourite.name);
    final choice = await askFoodAmount(context, favourite, entry: entry);
    switch (choice) {
      case null:
        return;
      case FoodAmountDelete():
        if (entry?.entryId case final id?) {
          await ref.read(logChatProvider.notifier).deleteEntry(id, deleted);
        }
      case FoodAmountSet(:final value, :final inServes):
        if (mounted) _tapped(favourite);
        onTap(favourite.withAmount(value, inServes: inServes));
    }
  }
}

/// A food chip's count of serves for the day, read as a total: "2 today".
class _Count extends StatelessWidget {
  const _Count(this.count, {super.key});

  final num count;

  @override
  Widget build(BuildContext context) {
    final shown = count == count.roundToDouble()
        ? '${count.round()}'
        : count.toStringAsFixed(1);
    return Container(
      constraints: const BoxConstraints(minWidth: 20),
      height: 20,
      padding: const EdgeInsets.symmetric(horizontal: TokenSpace.s4),
      alignment: Alignment.center,
      decoration: const ShapeDecoration(
        color: TokenColors.accentLight,
        shape: StadiumBorder(),
      ),
      child: Text(
        AppLocalizations.of(context).logFavouriteToday(shown),
        style: TokenText.caption.copyWith(
          color: TokenColors.textOnGradient,
          fontWeight: FontWeight.w700,
        ),
      ),
    );
  }
}

/// What the amount sheet chose: an amount, or to delete the day's entry.
sealed class FoodAmountChoice {
  const FoodAmountChoice();
}

/// Set the day's entry to [value], in serves or in the food's unit.
class FoodAmountSet extends FoodAmountChoice {
  const FoodAmountSet(this.value, {required this.inServes});

  final num value;
  final bool inServes;
}

/// Delete the day's entry.
class FoodAmountDelete extends FoodAmountChoice {
  const FoodAmountDelete();
}

/// Asks how much of a library food the day holds, or to delete it; null when
/// the sheet is closed.
Future<FoodAmountChoice?> askFoodAmount(
  BuildContext context,
  Favourite food, {
  FoodOnDay? entry,
}) => showAppSheet<FoodAmountChoice>(
  context: context,
  isScrollControlled: true,
  builder: (context) => FoodAmountSheet(food: food, entry: entry),
);

/// How much of a library food the day holds (D76): how many serves, with −
/// and +, or for a food measured by weight or volume, the exact grams or
/// millilitres; with Delete when the day has an entry of it.
class FoodAmountSheet extends StatefulWidget {
  const FoodAmountSheet({super.key, required this.food, this.entry});

  final Favourite food;

  /// The day's entry of the food, when there is one.
  final FoodOnDay? entry;

  @override
  State<FoodAmountSheet> createState() => _FoodAmountSheetState();
}

class _FoodAmountSheetState extends State<FoodAmountSheet> {
  late bool _inServes = widget.food.hasServe;
  late final num _startServes = widget.entry?.serves ?? 1;
  late final _amount = TextEditingController(
    text: _inServes ? _shown(_startServes) : '',
  );

  static String _shown(num n) => n == n.roundToDouble() ? '${n.round()}' : '$n';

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

  void _save() {
    final value = _value;
    if (value != null) {
      Navigator.of(context).pop(FoodAmountSet(value, inServes: _inServes));
    }
  }

  void _step(int by) => setState(() {
    final next = (_value ?? _startServes) + by;
    _amount.text = _shown(next < 1 ? 1 : next);
  });

  void _switch(bool inServes) => setState(() {
    _inServes = inServes;
    _amount.text = inServes ? _shown(_startServes) : '';
  });

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final food = widget.food;
    final unit = food.measure?.unit;
    final serve = food.serveInWords;
    final field = _field(l10n, food, unit);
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
              Text(l10n.logFoodToday(food.name), style: TokenText.title),
              if (serve.isNotEmpty) ...[
                const SizedBox(height: TokenSpace.s4),
                Text(
                  l10n.logFoodServeIs(serve),
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              ],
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
              if (_inServes) _servesRow(l10n, field) else field,
              if (widget.entry?.entryId != null) ...[
                const SizedBox(height: TokenSpace.s8),
                TextButton(
                  onPressed: () =>
                      Navigator.of(context).pop(const FoodAmountDelete()),
                  style: TextButton.styleFrom(
                    foregroundColor: TokenColors.statusError,
                  ),
                  child: Text(l10n.logFoodDeleteToday(food.name)),
                ),
              ],
            ],
          ),
        ),
        BottomActionBar(
          child: GradientButton(
            label: l10n.logFoodAmountSave,
            onPressed: _value == null ? null : _save,
          ),
        ),
      ],
    );
  }

  Widget _field(AppLocalizations l10n, Favourite food, String? unit) =>
      TextField(
        key: const ValueKey('foodAmount'),
        controller: _amount,
        autofocus: !_inServes,
        textAlign: _inServes ? TextAlign.center : TextAlign.start,
        keyboardType: const TextInputType.numberWithOptions(decimal: true),
        textInputAction: TextInputAction.done,
        onChanged: (_) => setState(() {}),
        onSubmitted: (_) => _save(),
        decoration: InputDecoration(
          labelText: _inServes
              ? l10n.logFoodAmountServes
              : switch (food.measure) {
                  FoodMeasure.grams => l10n.logFoodAmountGrams,
                  FoodMeasure.millilitres => l10n.logFoodAmountMillilitres,
                  _ => l10n.logFoodAmountPieces,
                },
          suffixText: _inServes ? null : unit,
        ),
      );

  Widget _servesRow(AppLocalizations l10n, Widget field) => Row(
    children: [
      IconButton.outlined(
        key: const ValueKey('foodAmountFewer'),
        tooltip: l10n.logFoodAmountFewer,
        onPressed: () => _step(-1),
        icon: const Icon(LucideIcons.minus),
      ),
      const SizedBox(width: TokenSpace.s12),
      Expanded(child: field),
      const SizedBox(width: TokenSpace.s12),
      IconButton.outlined(
        key: const ValueKey('foodAmountMore'),
        tooltip: l10n.logFoodAmountMore,
        onPressed: () => _step(1),
        icon: const Icon(LucideIcons.plus),
      ),
    ],
  );
}
