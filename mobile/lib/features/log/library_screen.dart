import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart'
    show ProviderListenable, ProviderOrFamily;
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import 'entry_view.dart';
import 'favourites.dart';

final libraryFoodsProvider = FutureProvider.autoDispose<List<FoodItemView>>(
  (ref) async =>
      (await ref.watch(apiProvider).library2.getLibraryFoods()).foods ??
      const [],
  retry: (_, _) => null,
);

final libraryMealsProvider = FutureProvider.autoDispose<List<MealTemplateView>>(
  (ref) async =>
      (await ref.watch(apiProvider).library2.getLibraryMeals()).meals ??
      const [],
  retry: (_, _) => null,
);

final libraryActivitiesProvider =
    FutureProvider.autoDispose<List<ActivityItemView>>(
      (ref) async =>
          (await ref.watch(apiProvider).library2.getLibraryActivities())
              .activities ??
          const [],
      retry: (_, _) => null,
    );

final librarySuggestionsProvider =
    FutureProvider.autoDispose<SuggestionsResponse>(
      (ref) => ref.watch(apiProvider).library2.getLibrarySuggestions(),
      retry: (_, _) => null,
    );

/// Your library (FR-FOOD-05, FR-ACT-04): foods with nutrition per unit,
/// meals you eat together, habitual activities with their typical burn, and
/// what you log often, offered for saving. Add, edit and archive each one.
class LibraryScreen extends ConsumerWidget {
  const LibraryScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return DefaultTabController(
      length: 4,
      child: ScreenBackground(
        child: Scaffold(
          backgroundColor: Colors.transparent,
          appBar: AppBar(
            leading: IconButton(
              icon: const Icon(LucideIcons.chevronLeft),
              tooltip: MaterialLocalizations.of(context).backButtonTooltip,
              onPressed: context.pop,
            ),
            title: Text(l10n.libraryTitle),
            bottom: TabBar(
              isScrollable: true,
              tabAlignment: TabAlignment.start,
              tabs: [
                Tab(text: l10n.libraryFoods),
                Tab(text: l10n.libraryMeals),
                Tab(text: l10n.libraryActivities),
                Tab(text: l10n.librarySuggestions),
              ],
            ),
          ),
          body: const TabBarView(
            children: [_Foods(), _Meals(), _Activities(), _Suggestions()],
          ),
        ),
      ),
    );
  }
}

/// Saves, then reloads [provider] and the favourites. Says why if it fails.
Future<bool> _save(
  BuildContext context,
  WidgetRef ref,
  Future<void> Function(LibraryClient api) change,
  List<ProviderOrFamily> reload,
) async {
  final l10n = AppLocalizations.of(context);
  final messenger = ScaffoldMessenger.of(context);
  try {
    await change(ref.read(apiProvider).library2);
    for (final provider in reload) {
      ref.invalidate(provider);
    }
    ref.invalidate(favouritesProvider);
    return true;
  } on Object catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
    return false;
  }
}

/// Asks before archiving [name].
Future<bool> _confirmArchive(BuildContext context, String name) async {
  final l10n = AppLocalizations.of(context);
  return await showDialog<bool>(
        context: context,
        builder: (context) => AlertDialog(
          title: Text(l10n.libraryArchiveTitle(name)),
          content: Text(l10n.libraryArchiveBody),
          actions: [
            TextButton(
              onPressed: () => Navigator.of(context).pop(false),
              child: Text(MaterialLocalizations.of(context).cancelButtonLabel),
            ),
            TextButton(
              onPressed: () => Navigator.of(context).pop(true),
              child: Text(l10n.libraryArchive),
            ),
          ],
        ),
      ) ??
      false;
}

/// A tab's list: its items in a card with an Add button, or why it's empty.
class _TabList<T> extends ConsumerWidget {
  const _TabList({
    required this.provider,
    required this.empty,
    required this.addLabel,
    required this.onAdd,
    required this.tile,
  });

  final ProviderListenable<AsyncValue<List<T>>> provider;
  final String empty;
  final String addLabel;
  final VoidCallback onAdd;
  final Widget Function(T item) tile;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final items = ref.watch(provider);
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s16,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ).clearSystemBar(context),
      children: [
        Align(
          alignment: AlignmentDirectional.centerStart,
          child: OutlinedButton.icon(
            onPressed: onAdd,
            icon: const Icon(LucideIcons.plus),
            label: Text(addLabel),
          ),
        ),
        const SizedBox(height: TokenLayout.cardGap),
        ...switch (items) {
          AsyncData(:final value) when value.isEmpty => [
            Text(
              empty,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ],
          AsyncData(:final value) => [
            GlassCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  for (final (index, item) in value.indexed) ...[
                    if (index > 0) const Divider(height: 1),
                    tile(item),
                  ],
                ],
              ),
            ),
          ],
          AsyncError(:final error) => [
            ErrorMessage(ApiProblem.from(error).message(l10n)),
          ],
          _ => [const Center(child: CircularProgressIndicator())],
        },
      ],
    );
  }
}

// --- Foods ---

class _Foods extends ConsumerWidget {
  const _Foods();

  Future<void> _open(
    BuildContext context,
    WidgetRef ref, [
    FoodItemView? food,
    FoodItemInput? start,
  ]) async {
    final result = await showAppSheet<_FormResult<FoodItemInput>>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => FoodForm(food: food, start: start),
    );
    if (result == null || !context.mounted) return;
    await _save(context, ref, (api) async {
      switch (result) {
        case _Archive():
          await api.deleteLibraryFoodsById(id: food!.id!);
        case _Saved(:final value) when food == null:
          await api.postLibraryFoods(body: value);
        case _Saved(:final value):
          await api.putLibraryFoodsById(id: food!.id!, body: value);
      }
    }, [libraryFoodsProvider, librarySuggestionsProvider]);
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return _TabList<FoodItemView>(
      provider: libraryFoodsProvider,
      empty: l10n.libraryNoFoods,
      addLabel: l10n.libraryAddFood,
      onAdd: () => _open(context, ref),
      tile: (food) => ListTile(
        leading: const Icon(LucideIcons.star),
        title: Text(food.name ?? ''),
        subtitle: Text(
          [
            l10n.libraryPer(
              l10n.logKcal(shownNumber(food.kcal ?? 0)),
              _basisLabel(l10n, food.basis?.value),
            ),
            ?_serveText(l10n, food),
          ].join(' · '),
        ),
        trailing: ProvenanceBadge(switch (food.provenance) {
          FoodItemViewProvenance.precise => EntryProvenance.precise,
          FoodItemViewProvenance.reconstructed => EntryProvenance.reconstructed,
          _ => EntryProvenance.estimated,
        }),
        onTap: () => _open(context, ref, food),
      ),
    );
  }
}

/// A food's standard serve, as its tile says it: "serve 250 ml" (D76).
String? _serveText(AppLocalizations l10n, FoodItemView food) {
  final size = food.serveSize;
  final unit = switch (food.basis) {
    FoodItemViewBasis.per100g => 'g',
    FoodItemViewBasis.per100ml => 'ml',
    _ => null,
  };
  if (size == null || unit == null) return null;
  return l10n.libraryServe('${shownNumber(size)} $unit');
}

String _basisLabel(AppLocalizations l10n, String? basis) => switch (basis) {
  'PER_100G' => l10n.libraryPer100g,
  'PER_100ML' => l10n.libraryPer100ml,
  'PER_PIECE' => l10n.libraryPerPiece,
  'PER_HOUR' => l10n.libraryPerHour,
  'PER_SESSION' => l10n.libraryPerSession,
  _ => l10n.libraryPerServing,
};

/// What a library form came back with.
sealed class _FormResult<T> {
  const _FormResult();
}

final class _Saved<T> extends _FormResult<T> {
  const _Saved(this.value);

  final T value;
}

final class _Archive<T> extends _FormResult<T> {
  const _Archive();
}

/// A number field's value, or null when it's blank.
num? _number(TextEditingController field) =>
    num.tryParse(field.text.trim().replaceAll(',', ''));

String _text(num? value) =>
    value == null ? '' : shownNumber(value).replaceAll(',', '');

/// Adds or edits a library food: its name, what the numbers are per, and its
/// nutrition.
class FoodForm extends StatefulWidget {
  const FoodForm({super.key, this.food, this.start});

  /// The food being edited; null to add one.
  final FoodItemView? food;

  /// What a new food starts with, such as a suggestion.
  final FoodItemInput? start;

  @override
  State<FoodForm> createState() => _FoodFormState();
}

class _FoodFormState extends State<FoodForm> {
  late final _name = TextEditingController(
    text: widget.food?.name ?? widget.start?.name ?? '',
  );
  late FoodItemInputBasis _basis = FoodItemInputBasis.fromJson(
    widget.food?.basis?.value ??
        widget.start?.basis.value ??
        FoodItemInputBasis.perServing.value,
  );
  late final _kcal = TextEditingController(
    text: _text(widget.food?.kcal ?? widget.start?.kcal),
  );
  late final _protein = TextEditingController(
    text: _text(widget.food?.proteinG ?? widget.start?.proteinG),
  );
  late final _carbs = TextEditingController(
    text: _text(widget.food?.carbsG ?? widget.start?.carbsG),
  );
  late final _fat = TextEditingController(
    text: _text(widget.food?.fatG ?? widget.start?.fatG),
  );
  late final _serving = TextEditingController(
    text: widget.food?.servingNote ?? widget.start?.servingNote ?? '',
  );
  // A food per 100 g or per 100 ml: its standard serve, in g or ml (D76).
  late final _serveSize = TextEditingController(
    text: _text(widget.food?.serveSize ?? widget.start?.serveSize),
  );
  String? _error;

  /// The unit a serve is in: g or ml for a food measured that way, or none.
  String? get _serveUnit => switch (_basis) {
    FoodItemInputBasis.per100g => 'g',
    FoodItemInputBasis.per100ml => 'ml',
    _ => null,
  };

  @override
  void dispose() {
    for (final field in [
      _name,
      _kcal,
      _protein,
      _carbs,
      _fat,
      _serving,
      _serveSize,
    ]) {
      field.dispose();
    }
    super.dispose();
  }

  void _submit() {
    final l10n = AppLocalizations.of(context);
    final name = _name.text.trim();
    final kcal = _number(_kcal);
    if (name.isEmpty || kcal == null) {
      setState(() => _error = l10n.libraryNameAndKcal);
      return;
    }
    final serving = _serving.text.trim();
    final serveSize = _serveUnit == null ? null : _number(_serveSize);
    if (serveSize != null && (serveSize < 0.1 || serveSize > 10000)) {
      setState(() => _error = l10n.libraryServeSizeRange);
      return;
    }
    Navigator.of(context).pop(
      _Saved(
        FoodItemInput(
          name: name,
          basis: _basis,
          kcal: kcal,
          proteinG: _number(_protein),
          carbsG: _number(_carbs),
          fatG: _number(_fat),
          servingNote: serving.isEmpty ? null : serving,
          serveSize: serveSize,
          aliases: widget.food?.aliases,
          provenance: FoodItemInputProvenance.fromJson(
            widget.food?.provenance?.value ??
                FoodItemInputProvenance.precise.value,
          ),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    const numberKeyboard = TextInputType.numberWithOptions(decimal: true);
    Widget grams(TextEditingController field, String label) => Expanded(
      child: TextField(
        controller: field,
        keyboardType: numberKeyboard,
        decoration: InputDecoration(labelText: label, suffixText: 'g'),
      ),
    );
    return _Sheet(
      title: widget.food == null ? l10n.libraryAddFood : l10n.libraryEditFood,
      error: _error,
      onSave: _submit,
      onArchive: widget.food == null
          ? null
          : () async {
              if (await _confirmArchive(context, widget.food!.name ?? '') &&
                  context.mounted) {
                Navigator.of(context).pop(const _Archive<FoodItemInput>());
              }
            },
      children: [
        TextField(
          controller: _name,
          maxLength: 100,
          decoration: InputDecoration(labelText: l10n.libraryName),
        ),
        DropdownButtonFormField<FoodItemInputBasis>(
          initialValue: _basis,
          decoration: InputDecoration(labelText: l10n.libraryNumbersPer),
          items: [
            for (final basis in FoodItemInputBasis.values)
              DropdownMenuItem(
                value: basis,
                child: Text(_basisLabel(l10n, basis.value)),
              ),
          ],
          onChanged: (basis) => setState(() => _basis = basis ?? _basis),
        ),
        if (_serveUnit case final unit?) ...[
          const SizedBox(height: TokenSpace.s8),
          TextField(
            key: const ValueKey('serveSize'),
            controller: _serveSize,
            keyboardType: numberKeyboard,
            decoration: InputDecoration(
              labelText: l10n.libraryServeSize,
              helperText: l10n.libraryServeSizeHelp,
              suffixText: unit,
            ),
          ),
        ],
        const SizedBox(height: TokenSpace.s8),
        TextField(
          controller: _kcal,
          keyboardType: numberKeyboard,
          decoration: InputDecoration(
            labelText: l10n.logEnergy,
            suffixText: l10n.logKcalUnit,
          ),
        ),
        const SizedBox(height: TokenSpace.s8),
        Row(
          children: [
            grams(_protein, l10n.dayProtein),
            const SizedBox(width: TokenSpace.s8),
            grams(_carbs, l10n.dayCarbs),
            const SizedBox(width: TokenSpace.s8),
            grams(_fat, l10n.dayFat),
          ],
        ),
        const SizedBox(height: TokenSpace.s8),
        TextField(
          controller: _serving,
          maxLength: 100,
          decoration: InputDecoration(
            labelText: l10n.libraryServingNote,
            hintText: l10n.libraryServingHint,
          ),
        ),
      ],
    );
  }
}

// --- Meals ---

class _Meals extends ConsumerWidget {
  const _Meals();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return _TabList<MealTemplateView>(
      provider: libraryMealsProvider,
      empty: l10n.libraryNoMeals,
      addLabel: l10n.libraryAddMeal,
      onAdd: () => openMealForm(context, ref),
      tile: (meal) => ListTile(
        leading: const Icon(LucideIcons.utensils),
        title: Text(meal.name ?? ''),
        subtitle: Text(
          [
            l10n.logKcal(shownNumber((meal.kcal ?? 0).round())),
            l10n.libraryMealItems(meal.items?.length ?? 0),
          ].join(' · '),
        ),
        onTap: () => openMealForm(context, ref, meal: meal),
      ),
    );
  }
}

/// Adds or edits a meal template, saving it when the form says so.
Future<void> openMealForm(
  BuildContext context,
  WidgetRef ref, {
  MealTemplateView? meal,
  MealTemplateInput? start,
}) async {
  final result = await showAppSheet<_FormResult<MealTemplateInput>>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    builder: (_) => MealForm(meal: meal, start: start),
  );
  if (result == null || !context.mounted) return;
  await _save(context, ref, (api) async {
    switch (result) {
      case _Archive():
        await api.deleteLibraryMealsById(id: meal!.id!);
      case _Saved(:final value) when meal == null:
        await api.postLibraryMeals(body: value);
      case _Saved(:final value):
        await api.putLibraryMealsById(id: meal!.id!, body: value);
    }
  }, [libraryMealsProvider, librarySuggestionsProvider]);
}

/// A meal: its name and the foods in it, each with its kcal.
class MealForm extends StatefulWidget {
  const MealForm({super.key, this.meal, this.start});

  final MealTemplateView? meal;
  final MealTemplateInput? start;

  @override
  State<MealForm> createState() => _MealFormState();
}

class _MealFormState extends State<MealForm> {
  late final _name = TextEditingController(
    text: widget.meal?.name ?? widget.start?.name ?? '',
  );
  late final List<MealItem> _kept =
      widget.meal?.items ?? widget.start?.items ?? const [];
  late final _rows = [
    for (final item in _kept)
      (
        TextEditingController(text: item.description),
        TextEditingController(text: _text(item.kcal)),
      ),
  ];
  String? _error;

  @override
  void dispose() {
    _name.dispose();
    for (final (description, kcal) in _rows) {
      description.dispose();
      kcal.dispose();
    }
    super.dispose();
  }

  void _submit() {
    final l10n = AppLocalizations.of(context);
    final name = _name.text.trim();
    final items = [
      for (final (index, (description, kcal)) in _rows.indexed)
        if (description.text.trim().isNotEmpty)
          MealItem(
            description: description.text.trim(),
            kcal: _number(kcal),
            // Keep what the form doesn't show, for the items it started with.
            foodItemId: index < _kept.length ? _kept[index].foodItemId : null,
            quantity: index < _kept.length ? _kept[index].quantity : null,
            unit: index < _kept.length ? _kept[index].unit : null,
            proteinG: index < _kept.length ? _kept[index].proteinG : null,
            carbsG: index < _kept.length ? _kept[index].carbsG : null,
            fatG: index < _kept.length ? _kept[index].fatG : null,
          ),
    ];
    if (name.isEmpty || items.isEmpty) {
      setState(() => _error = l10n.libraryMealNeeds);
      return;
    }
    Navigator.of(context).pop(
      _Saved(
        MealTemplateInput(
          name: name,
          items: items,
          mealSlot: switch (widget.meal?.mealSlot?.value ??
              widget.start?.mealSlot?.value) {
            final String slot => MealTemplateInputMealSlot.fromJson(slot),
            null => null,
          },
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return _Sheet(
      title: widget.meal == null ? l10n.libraryAddMeal : l10n.libraryEditMeal,
      error: _error,
      onSave: _submit,
      onArchive: widget.meal == null
          ? null
          : () async {
              if (await _confirmArchive(context, widget.meal!.name ?? '') &&
                  context.mounted) {
                Navigator.of(context).pop(const _Archive<MealTemplateInput>());
              }
            },
      children: [
        TextField(
          controller: _name,
          maxLength: 100,
          decoration: InputDecoration(labelText: l10n.libraryName),
        ),
        SectionLabel(l10n.libraryInTheMeal),
        for (final (index, (description, kcal)) in _rows.indexed)
          Row(
            children: [
              Expanded(
                flex: 3,
                child: TextField(
                  controller: description,
                  decoration: InputDecoration(
                    labelText: l10n.libraryMealItem(index + 1),
                  ),
                ),
              ),
              const SizedBox(width: TokenSpace.s8),
              Expanded(
                child: TextField(
                  controller: kcal,
                  keyboardType: const TextInputType.numberWithOptions(
                    decimal: true,
                  ),
                  decoration: InputDecoration(labelText: l10n.logKcalUnit),
                ),
              ),
              IconButton(
                tooltip: l10n.libraryRemoveItem,
                icon: const Icon(LucideIcons.x),
                onPressed: () => setState(() => _rows.removeAt(index)),
              ),
            ],
          ),
        Align(
          alignment: AlignmentDirectional.centerStart,
          child: TextButton.icon(
            onPressed: () => setState(
              () =>
                  _rows.add((TextEditingController(), TextEditingController())),
            ),
            icon: const Icon(LucideIcons.plus),
            label: Text(l10n.libraryAddItem),
          ),
        ),
      ],
    );
  }
}

// --- Activities ---

class _Activities extends ConsumerWidget {
  const _Activities();

  Future<void> _open(
    BuildContext context,
    WidgetRef ref, [
    ActivityItemView? activity,
  ]) async {
    final result = await showAppSheet<_FormResult<ActivityItemInput>>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => ActivityForm(activity: activity),
    );
    if (result == null || !context.mounted) return;
    await _save(context, ref, (api) async {
      switch (result) {
        case _Archive():
          await api.deleteLibraryActivitiesById(id: activity!.id!);
        case _Saved(:final value) when activity == null:
          await api.postLibraryActivities(body: value);
        case _Saved(:final value):
          await api.putLibraryActivitiesById(id: activity!.id!, body: value);
      }
    }, [libraryActivitiesProvider]);
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return _TabList<ActivityItemView>(
      provider: libraryActivitiesProvider,
      empty: l10n.libraryNoActivities,
      addLabel: l10n.libraryAddActivity,
      onAdd: () => _open(context, ref),
      tile: (activity) => ListTile(
        leading: const Icon(LucideIcons.activity),
        title: Text(activity.name ?? ''),
        subtitle: Text(
          [
            l10n.libraryPer(
              l10n.logKcalBurned(
                shownNumber((activity.typicalActiveKcal ?? 0).round()),
              ),
              _basisLabel(l10n, activity.basis?.value),
            ),
            if ((activity.samples ?? 0) > 0)
              l10n.libraryLearned(activity.samples!),
          ].join(' · '),
        ),
        onTap: () => _open(context, ref, activity),
      ),
    );
  }
}

/// A habitual activity: its name, type and typical burn (FR-ACT-04).
class ActivityForm extends StatefulWidget {
  const ActivityForm({super.key, this.activity});

  final ActivityItemView? activity;

  @override
  State<ActivityForm> createState() => _ActivityFormState();
}

class _ActivityFormState extends State<ActivityForm> {
  late final _name = TextEditingController(text: widget.activity?.name ?? '');
  late final _type = TextEditingController(text: widget.activity?.type ?? '');
  late ActivityItemInputBasis _basis = ActivityItemInputBasis.fromJson(
    widget.activity?.basis?.value ?? ActivityItemInputBasis.perSession.value,
  );
  late final _kcal = TextEditingController(
    text: _text(widget.activity?.typicalActiveKcal),
  );
  late final _minutes = TextEditingController(
    text: _text(widget.activity?.typicalDurationMin),
  );
  String? _error;

  @override
  void dispose() {
    for (final field in [_name, _type, _kcal, _minutes]) {
      field.dispose();
    }
    super.dispose();
  }

  void _submit() {
    final l10n = AppLocalizations.of(context);
    final name = _name.text.trim();
    final kcal = _number(_kcal);
    if (name.isEmpty || kcal == null) {
      setState(() => _error = l10n.libraryNameAndKcal);
      return;
    }
    final type = _type.text.trim().toLowerCase();
    Navigator.of(context).pop(
      _Saved(
        ActivityItemInput(
          name: name,
          type: type.isEmpty ? 'other' : type,
          basis: _basis,
          typicalActiveKcal: kcal,
          typicalDurationMin: _number(_minutes),
          aliases: widget.activity?.aliases,
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    const numberKeyboard = TextInputType.numberWithOptions(decimal: true);
    return _Sheet(
      title: widget.activity == null
          ? l10n.libraryAddActivity
          : l10n.libraryEditActivity,
      error: _error,
      onSave: _submit,
      onArchive: widget.activity == null
          ? null
          : () async {
              if (await _confirmArchive(context, widget.activity!.name ?? '') &&
                  context.mounted) {
                Navigator.of(context).pop(const _Archive<ActivityItemInput>());
              }
            },
      children: [
        TextField(
          controller: _name,
          maxLength: 100,
          decoration: InputDecoration(labelText: l10n.libraryName),
        ),
        TextField(
          controller: _type,
          maxLength: 40,
          decoration: InputDecoration(
            labelText: l10n.libraryActivityType,
            hintText: l10n.libraryActivityTypeHint,
          ),
        ),
        DropdownButtonFormField<ActivityItemInputBasis>(
          initialValue: _basis,
          decoration: InputDecoration(labelText: l10n.libraryNumbersPer),
          items: [
            for (final basis in ActivityItemInputBasis.values)
              DropdownMenuItem(
                value: basis,
                child: Text(_basisLabel(l10n, basis.value)),
              ),
          ],
          onChanged: (basis) => setState(() => _basis = basis ?? _basis),
        ),
        const SizedBox(height: TokenSpace.s8),
        TextField(
          controller: _kcal,
          keyboardType: numberKeyboard,
          decoration: InputDecoration(
            labelText: l10n.libraryTypicalBurn,
            suffixText: l10n.logKcalUnit,
          ),
        ),
        const SizedBox(height: TokenSpace.s8),
        TextField(
          controller: _minutes,
          keyboardType: numberKeyboard,
          decoration: InputDecoration(
            labelText: l10n.libraryTypicalMinutes,
            suffixText: l10n.libraryMinutesUnit,
          ),
        ),
      ],
    );
  }
}

// --- Suggestions ---

/// What you log often, offered for saving (FR-FOOD-05).
class _Suggestions extends ConsumerWidget {
  const _Suggestions();

  Future<void> _saveFood(
    BuildContext context,
    WidgetRef ref,
    FoodSuggestion suggestion,
  ) async {
    // Worked out per 100 g, 100 ml, piece or serving by the server where it
    // could be, so any later amount scales; otherwise per serving as logged.
    final perUnit = suggestion.food;
    final food = suggestion.example?.food;
    final start = perUnit != null
        ? FoodItemInput(
            name: perUnit.name,
            basis: perUnit.basis,
            servingNote: perUnit.servingNote,
            serveSize: perUnit.serveSize,
            kcal: perUnit.kcal,
            proteinG: perUnit.proteinG,
            carbsG: perUnit.carbsG,
            fatG: perUnit.fatG,
            sugarG: perUnit.sugarG,
            fibreG: perUnit.fibreG,
            alcoholStd: perUnit.alcoholStd,
            provenance: perUnit.provenance ?? FoodItemInputProvenance.estimated,
          )
        : FoodItemInput(
            name: suggestion.description ?? '',
            basis: FoodItemInputBasis.perServing,
            kcal: food?.kcal ?? 0,
            proteinG: food?.proteinG,
            carbsG: food?.carbsG,
            fatG: food?.fatG,
            provenance: FoodItemInputProvenance.estimated,
          );
    final result = await showAppSheet<_FormResult<FoodItemInput>>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => FoodForm(start: start),
    );
    if (result is! _Saved<FoodItemInput> || !context.mounted) return;
    await _save(
      context,
      ref,
      (api) => api.postLibraryFoods(body: result.value),
      [libraryFoodsProvider, librarySuggestionsProvider],
    );
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final suggestions = ref.watch(librarySuggestionsProvider);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s16,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ).clearSystemBar(context),
      children: switch (suggestions) {
        AsyncData(:final value)
            when (value.foods ?? const []).isEmpty &&
                (value.meals ?? const []).isEmpty =>
          [Text(l10n.libraryNoSuggestions, style: muted)],
        AsyncData(:final value) => [
          Text(l10n.librarySuggestionsIntro, style: muted),
          const SizedBox(height: TokenLayout.cardGap),
          for (final food in value.foods ?? const <FoodSuggestion>[]) ...[
            GlassCard(
              padding: EdgeInsets.zero,
              child: ListTile(
                leading: const Icon(LucideIcons.star),
                title: Text(food.description ?? ''),
                subtitle: Text(l10n.libraryTimes(food.times ?? 0)),
                trailing: TextButton(
                  onPressed: () => _saveFood(context, ref, food),
                  child: Text(l10n.librarySave),
                ),
              ),
            ),
            const SizedBox(height: TokenSpace.s8),
          ],
          for (final meal in value.meals ?? const <MealSuggestion>[]) ...[
            GlassCard(
              padding: EdgeInsets.zero,
              child: ListTile(
                leading: const Icon(LucideIcons.utensils),
                title: Text((meal.descriptions ?? const []).join(', ')),
                subtitle: Text(l10n.libraryTimesTogether(meal.times ?? 0)),
                trailing: TextButton(
                  onPressed: () => openMealForm(
                    context,
                    ref,
                    start: MealTemplateInput(
                      name: '',
                      items: [
                        for (final description
                            in meal.descriptions ?? const <String>[])
                          MealItem(description: description),
                      ],
                      mealSlot: switch (meal.mealSlot?.value) {
                        final String slot => MealTemplateInputMealSlot.fromJson(
                          slot,
                        ),
                        null => null,
                      },
                    ),
                  ),
                  child: Text(l10n.librarySaveMeal),
                ),
              ),
            ),
            const SizedBox(height: TokenSpace.s8),
          ],
        ],
        AsyncError(:final error) => [
          ErrorMessage(ApiProblem.from(error).message(l10n)),
        ],
        _ => [const Center(child: CircularProgressIndicator())],
      },
    );
  }
}

/// The bottom sheet every library form shares: a title, the fields, an
/// error, Save, and Archive for an existing item.
class _Sheet extends StatelessWidget {
  const _Sheet({
    required this.title,
    required this.children,
    required this.onSave,
    this.onArchive,
    this.error,
  });

  final String title;
  final List<Widget> children;
  final VoidCallback onSave;
  final VoidCallback? onArchive;
  final String? error;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(title, style: TokenText.title),
        const SizedBox(height: TokenSpace.s16),
        ...children,
        if (error case final error?) ...[
          const SizedBox(height: TokenSpace.s12),
          ErrorMessage(error),
        ],
        const SizedBox(height: TokenSpace.s20),
        GradientButton(label: l10n.logSave, onPressed: onSave),
        if (onArchive != null) ...[
          const SizedBox(height: TokenSpace.s8),
          TextButton.icon(
            onPressed: onArchive,
            icon: const Icon(LucideIcons.archive),
            label: Text(l10n.libraryArchive),
          ),
        ],
      ],
    );
  }
}
