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

part 'library_forms.dart';

final libraryFoodsProvider = FutureProvider.autoDispose<List<FoodItemView>>(
  (ref) async =>
      (await ref.watch(apiProvider).library2.getLibraryFoods()).foods,
  retry: (_, _) => null,
);

final libraryMealsProvider = FutureProvider.autoDispose<List<MealTemplateView>>(
  (ref) async =>
      (await ref.watch(apiProvider).library2.getLibraryMeals()).meals,
  retry: (_, _) => null,
);

final libraryActivitiesProvider =
    FutureProvider.autoDispose<List<ActivityItemView>>(
      (ref) async =>
          (await ref.watch(apiProvider).library2.getLibraryActivities())
              .activities,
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
    final problem = ApiProblem.from(error);
    // Changed on another device first: show what's saved now (FR-SYNC-05).
    if (problem.reason == ApiProblem.changedElsewhereReason) {
      for (final provider in reload) {
        ref.invalidate(provider);
      }
    }
    messenger.showSnackBar(SnackBar(content: Text(problem.message(l10n))));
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
          await api.deleteLibraryFoodsById(
            id: food!.id!,
            expectedVersion: food.version,
          );
        case _Saved(:final value) when food == null:
          await api.postLibraryFoods(body: value);
        case _Saved(:final value):
          await api.putLibraryFoodsById(
            id: food!.id!,
            body: FoodItemInput.fromJson({
              ...value.toJson(),
              'expectedVersion': food.version,
            }),
          );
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
            l10n.libraryMealItems(meal.items.length),
          ].join(' · '),
        ),
        onTap: () => openMealForm(context, ref, meal: meal),
      ),
    );
  }
}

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
          await api.deleteLibraryActivitiesById(
            id: activity!.id!,
            expectedVersion: activity.version,
          );
        case _Saved(:final value) when activity == null:
          await api.postLibraryActivities(body: value);
        case _Saved(:final value):
          await api.putLibraryActivitiesById(
            id: activity!.id!,
            body: ActivityItemInput.fromJson({
              ...value.toJson(),
              'expectedVersion': activity.version,
            }),
          );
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
            if ((activity.samples) > 0) l10n.libraryLearned(activity.samples),
          ].join(' · '),
        ),
        onTap: () => _open(context, ref, activity),
      ),
    );
  }
}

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
            when (value.foods).isEmpty && (value.meals).isEmpty =>
          [Text(l10n.libraryNoSuggestions, style: muted)],
        AsyncData(:final value) => [
          Text(l10n.librarySuggestionsIntro, style: muted),
          const SizedBox(height: TokenLayout.cardGap),
          for (final food in value.foods) ...[
            _foodCard(context, ref, l10n, food),
            const SizedBox(height: TokenSpace.s8),
          ],
          for (final meal in value.meals) ...[
            _mealCard(context, ref, l10n, meal),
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

  Widget _foodCard(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n,
    FoodSuggestion food,
  ) => GlassCard(
    padding: EdgeInsets.zero,
    child: ListTile(
      leading: const Icon(LucideIcons.star),
      title: Text(food.description ?? ''),
      subtitle: Text(l10n.libraryTimes(food.times)),
      trailing: TextButton(
        onPressed: () => _saveFood(context, ref, food),
        child: Text(l10n.librarySave),
      ),
    ),
  );

  Widget _mealCard(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n,
    MealSuggestion meal,
  ) => GlassCard(
    padding: EdgeInsets.zero,
    child: ListTile(
      leading: const Icon(LucideIcons.utensils),
      title: Text((meal.descriptions).join(', ')),
      subtitle: Text(l10n.libraryTimesTogether(meal.times)),
      trailing: TextButton(
        onPressed: () => openMealForm(
          context,
          ref,
          start: MealTemplateInput(
            name: '',
            items: [
              for (final description in meal.descriptions)
                MealItem(description: description),
            ],
            mealSlot: switch (meal.mealSlot?.value) {
              final String slot => MealTemplateInputMealSlot.fromJson(slot),
              null => null,
            },
          ),
        ),
        child: Text(l10n.librarySaveMeal),
      ),
    ),
  );
}
