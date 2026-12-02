import { useState } from 'react';
import { useSearchParams } from 'react-router';
import { Search, Star, Utensils } from 'lucide-react';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import {
  foodDraft,
  mealDraft,
  suggestedFood,
  useSuggestions,
  type Food,
  type FoodDraft,
  type Meal,
  type MealDraft,
} from './data';
import type { Start } from './LibraryTable';
import { ActivitiesTable, ExercisesTable, FoodsTable, MealsTable } from './Tables';
import styles from './Library.module.css';

type Tab = 'foods' | 'meals' | 'activities' | 'exercises' | 'suggestions';

const TABS: { value: Tab; label: string }[] = [
  { value: 'foods', label: 'Foods' },
  { value: 'meals', label: 'Meals' },
  { value: 'activities', label: 'Activities' },
  { value: 'exercises', label: 'Exercises' },
  { value: 'suggestions', label: 'Suggestions' },
];

/**
 * Your libraries (FR-FOOD-05, WEB.md §1): the foods, meals and activities you log with one tap, and
 * your exercises, as tables to sort, search and edit in place, and what you log often, offered for
 * saving.
 */
export default function LibrariesPage() {
  const [params, setParams] = useSearchParams();
  const tab = TABS.find((t) => t.value === params.get('tab'))?.value ?? 'foods';
  const [search, setSearch] = useState('');
  const [startFood, setStartFood] = useState<Start<Food, FoodDraft> | null>(null);
  const [startMeal, setStartMeal] = useState<Start<Meal, MealDraft> | null>(null);
  const show = (next: Tab) =>
    setParams((current) => {
      const out = new URLSearchParams(current);
      if (next === 'foods') out.delete('tab');
      else out.set('tab', next);
      return out;
    });

  return (
    <Page title="Libraries">
      <div className={styles.toolbar}>
        <Segmented label="Library" segments={TABS} value={tab} onChange={show} />
        {tab !== 'suggestions' && (
          <label className={styles.search}>
            <Search aria-hidden />
            <input
              type="search"
              placeholder={`Search ${tab}`}
              aria-label={`Search ${tab}`}
              value={search}
              onChange={(e) => setSearch(e.target.value)}
            />
          </label>
        )}
      </div>
      {tab === 'foods' && (
        <FoodsTable search={search} start={startFood} onStarted={() => setStartFood(null)} />
      )}
      {tab === 'meals' && (
        <MealsTable search={search} start={startMeal} onStarted={() => setStartMeal(null)} />
      )}
      {tab === 'activities' && <ActivitiesTable search={search} />}
      {tab === 'exercises' && <ExercisesTable search={search} />}
      {tab === 'suggestions' && (
        <SuggestionsList
          onFood={(food) => {
            setSearch('');
            setStartFood({ draft: foodDraft(food) });
            show('foods');
          }}
          onMeal={(meal) => {
            setSearch('');
            setStartMeal({ draft: mealDraft(meal) });
            show('meals');
          }}
        />
      )}
    </Page>
  );
}

function SuggestionsList({
  onFood,
  onMeal,
}: {
  onFood: (food: ReturnType<typeof suggestedFood>) => void;
  onMeal: (meal: Parameters<typeof mealDraft>[0]) => void;
}) {
  const suggestions = useSuggestions();
  const foods = suggestions.data?.foods ?? [];
  const meals = suggestions.data?.meals ?? [];
  return (
    <GlassCard className={styles.card} aria-labelledby="suggestions-title">
      <h2 id="suggestions-title" className="visually-hidden">
        Suggestions
      </h2>
      {suggestions.isPending && <p className="muted">Loading…</p>}
      {suggestions.isError && <p className="muted">The suggestions couldn’t load.</p>}
      {suggestions.isSuccess && foods.length + meals.length === 0 && (
        <p className="muted">Nothing to suggest yet. Things you log often show up here, ready to save.</p>
      )}
      {foods.length + meals.length > 0 && (
        <>
          <p className="muted">You log these often. Save them to log with one tap next time.</p>
          <ul className={styles.suggestions}>
            {foods.map((food) => (
              <li key={`food-${food.description}`}>
                <Star aria-hidden />
                <span className={styles.grow}>
                  {food.description}
                  <span className="caption muted">
                    {food.times === 1 ? 'Logged once' : `Logged ${food.times ?? 0} times`}
                  </span>
                </span>
                <Button onClick={() => onFood(suggestedFood(food))}>Save as a food</Button>
              </li>
            ))}
            {meals.map((meal) => (
              <li key={`meal-${(meal.descriptions ?? []).join('|')}`}>
                <Utensils aria-hidden />
                <span className={styles.grow}>
                  {(meal.descriptions ?? []).join(', ')}
                  <span className="caption muted">
                    {meal.times === 1 ? 'Eaten together once' : `Eaten together ${meal.times ?? 0} times`}
                  </span>
                </span>
                <Button
                  onClick={() =>
                    onMeal({
                      name: '',
                      mealSlot: meal.mealSlot ?? null,
                      items: (meal.descriptions ?? []).map((description) => ({ description })),
                    })
                  }
                >
                  Save as a meal
                </Button>
              </li>
            ))}
          </ul>
        </>
      )}
    </GlassCard>
  );
}
