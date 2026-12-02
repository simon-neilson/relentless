import { useQuery } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';

type Schemas = components['schemas'];
export type Food = Schemas['FoodItemView'];
export type FoodInput = Schemas['FoodItemInput'];
export type Meal = Schemas['MealTemplateView'];
export type MealInput = Schemas['MealTemplateInput'];
export type MealItem = Schemas['MealItem'];
export type Activity = Schemas['ActivityItemView'];
export type ActivityInput = Schemas['ActivityItemInput'];
export type Suggestions = Schemas['SuggestionsResponse'];
export type FoodSuggestion = Schemas['FoodSuggestion'];
export type MealSuggestion = Schemas['MealSuggestion'];

export type FoodBasis = FoodInput['basis'];
export type ActivityBasis = ActivityInput['basis'];
export type MealSlot = NonNullable<MealInput['mealSlot']>;

export const libraryKeys = {
  all: ['library'] as const,
  foods: ['library', 'foods'] as const,
  meals: ['library', 'meals'] as const,
  activities: ['library', 'activities'] as const,
  suggestions: ['library', 'suggestions'] as const,
};

export function useFoods() {
  return useQuery({
    queryKey: libraryKeys.foods,
    queryFn: async () => data(await api.GET('/api/v1/library/foods')).foods ?? [],
  });
}

export function useMeals() {
  return useQuery({
    queryKey: libraryKeys.meals,
    queryFn: async () => data(await api.GET('/api/v1/library/meals')).meals ?? [],
  });
}

export function useActivities() {
  return useQuery({
    queryKey: libraryKeys.activities,
    queryFn: async () => data(await api.GET('/api/v1/library/activities')).activities ?? [],
  });
}

export function useSuggestions() {
  return useQuery({
    queryKey: libraryKeys.suggestions,
    queryFn: async () => data(await api.GET('/api/v1/library/suggestions')),
  });
}

export const FOOD_BASES: { value: FoodBasis; label: string }[] = [
  { value: 'PER_100G', label: '100 g' },
  { value: 'PER_100ML', label: '100 ml' },
  { value: 'PER_PIECE', label: 'piece' },
  { value: 'PER_SERVING', label: 'serving' },
];

export const ACTIVITY_BASES: { value: ActivityBasis; label: string }[] = [
  { value: 'PER_SESSION', label: 'session' },
  { value: 'PER_HOUR', label: 'hour' },
];

export const MEAL_SLOTS: { value: MealSlot; label: string }[] = [
  { value: 'BREAKFAST', label: 'Breakfast' },
  { value: 'LUNCH', label: 'Lunch' },
  { value: 'DINNER', label: 'Dinner' },
  { value: 'SNACK', label: 'Snack' },
  { value: 'DRINK', label: 'Drink' },
];

export const PROVENANCE: Record<string, string> = {
  PRECISE: 'Precise',
  ESTIMATED: 'Estimated',
  RECONSTRUCTED: 'Reconstructed',
};

export const LEARNED_FROM: Record<string, string> = {
  DEVICE: 'From your watch',
  CONFIRMED: 'From what you confirmed',
  EDITED: 'Typed in',
};

export const basisLabel = (basis: string | undefined) =>
  [...FOOD_BASES, ...ACTIVITY_BASES].find((b) => b.value === basis)?.label ?? 'serving';

export const slotLabel = (slot: string | null | undefined) =>
  MEAL_SLOTS.find((s) => s.value === slot)?.label ?? 'Any time';

/** An activity type as words: "strength_training" reads "Strength training". */
export function typeLabel(type: string | undefined): string {
  const text = (type ?? '').replace(/_+/g, ' ').trim();
  return text ? text.charAt(0).toUpperCase() + text.slice(1) : 'Other';
}

/** An activity type as the server keeps it: lower case, words joined by underscores. */
export function typeKey(text: string): string {
  const key = text
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '_')
    .replace(/^[^a-z]+|_+$/g, '')
    .slice(0, 40);
  return key || 'other';
}

/**
 * A typed number: blank is null, anything else must be a number in its range. Returns undefined
 * when it isn't, so the field can say so.
 */
export function parseNumber(text: string, min: number, max: number): number | null | undefined {
  const trimmed = text.trim().replace(',', '.');
  if (!trimmed) return null;
  const value = Number(trimmed);
  return Number.isFinite(value) && value >= min && value <= max ? value : undefined;
}

export const numberText = (value: number | null | undefined) => (value == null ? '' : String(value));

/** Whether an item's name or one of its other names has the search in it. */
export function matches(search: string, name: string | undefined, aliases?: string[] | null): boolean {
  const needle = search.trim().toLowerCase();
  if (!needle) return true;
  return [name ?? '', ...(aliases ?? [])].some((text) => text.toLowerCase().includes(needle));
}

export interface Sort {
  column: string;
  descending: boolean;
}

/** Rows ordered by a value; a missing value always goes last, whichever way the sort runs. */
export function sortBy<T>(
  rows: T[],
  value: (row: T) => string | number | null | undefined,
  descending: boolean,
) {
  return [...rows].sort((a, b) => {
    const x = value(a);
    const y = value(b);
    if (x == null || x === '') return y == null || y === '' ? 0 : 1;
    if (y == null || y === '') return -1;
    const order =
      typeof x === 'number' && typeof y === 'number'
        ? x - y
        : String(x).localeCompare(String(y), 'en-AU', { sensitivity: 'base' });
    return descending ? -order : order;
  });
}

const thisYear = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });
const otherYear = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short', year: 'numeric' });

/** "2 Dec", or "2 Dec 2025" from another year. */
export function lastUsed(instant: string | null | undefined, now: Date = new Date()): string {
  if (!instant) return 'Never';
  const day = new Date(instant);
  return (day.getFullYear() === now.getFullYear() ? thisYear : otherYear).format(day);
}

// --- Drafts: what the editing row holds, as typed. ---

export interface FoodDraft {
  name: string;
  basis: FoodBasis;
  kcal: string;
  proteinG: string;
  carbsG: string;
  fatG: string;
  fibreG: string;
  sugarG: string;
  alcoholStd: string;
  servingNote: string;
  /** Where the numbers came from: kept, not edited. */
  provenance: NonNullable<FoodInput['provenance']>;
}

export function foodDraft(food?: Partial<FoodInput>): FoodDraft {
  return {
    name: food?.name ?? '',
    basis: food?.basis ?? 'PER_SERVING',
    kcal: numberText(food?.kcal),
    proteinG: numberText(food?.proteinG),
    carbsG: numberText(food?.carbsG),
    fatG: numberText(food?.fatG),
    fibreG: numberText(food?.fibreG),
    sugarG: numberText(food?.sugarG),
    alcoholStd: numberText(food?.alcoholStd),
    servingNote: food?.servingNote ?? '',
    provenance: food?.provenance ?? 'PRECISE',
  };
}

export type Checked<T> = { ok: true; input: T } | { ok: false; problems: Record<string, string> };

/** The food to save from a draft, or what's wrong with it. Other names are kept from the food. */
export function foodInput(draft: FoodDraft, kept?: Pick<Food, 'aliases'>): Checked<FoodInput> {
  const problems: Record<string, string> = {};
  const name = draft.name.trim();
  if (!name) problems.name = 'Give it a name.';
  const kcal = parseNumber(draft.kcal, 0, 20000);
  if (kcal == null) problems.kcal = kcal === null ? 'Give its kcal.' : 'kcal is from 0 to 20,000.';
  const grams = (key: 'proteinG' | 'carbsG' | 'fatG' | 'fibreG' | 'sugarG') => {
    const value = parseNumber(draft[key], 0, 2000);
    if (value === undefined) problems[key] = 'From 0 to 2,000 g.';
    return value ?? null;
  };
  const input: FoodInput = {
    name,
    basis: draft.basis,
    kcal: kcal ?? 0,
    proteinG: grams('proteinG'),
    carbsG: grams('carbsG'),
    fatG: grams('fatG'),
    fibreG: grams('fibreG'),
    sugarG: grams('sugarG'),
    alcoholStd: null,
    servingNote: draft.servingNote.trim() || null,
    aliases: kept?.aliases ?? null,
    provenance: draft.provenance,
  };
  const alcohol = parseNumber(draft.alcoholStd, 0, 100);
  if (alcohol === undefined) problems.alcoholStd = 'From 0 to 100 standard drinks.';
  input.alcoholStd = alcohol ?? null;
  return Object.keys(problems).length ? { ok: false, problems } : { ok: true, input };
}

export interface ActivityDraft {
  name: string;
  type: string;
  basis: ActivityBasis;
  typicalActiveKcal: string;
  typicalDurationMin: string;
}

export function activityDraft(activity?: Activity): ActivityDraft {
  return {
    name: activity?.name ?? '',
    type: activity?.type ? typeLabel(activity.type) : '',
    basis: activity?.basis ?? 'PER_SESSION',
    typicalActiveKcal: numberText(activity?.typicalActiveKcal),
    typicalDurationMin: numberText(activity?.typicalDurationMin),
  };
}

export function activityInput(
  draft: ActivityDraft,
  kept?: Pick<Activity, 'aliases'>,
): Checked<ActivityInput> {
  const problems: Record<string, string> = {};
  const name = draft.name.trim();
  if (!name) problems.name = 'Give it a name.';
  const kcal = parseNumber(draft.typicalActiveKcal, 0, 20000);
  if (kcal == null)
    problems.typicalActiveKcal = kcal === null ? 'Give its usual burn.' : 'kcal is from 0 to 20,000.';
  const minutes = parseNumber(draft.typicalDurationMin, 1, 2880);
  if (minutes === undefined) problems.typicalDurationMin = 'From 1 to 2,880 minutes.';
  if (Object.keys(problems).length) return { ok: false, problems };
  return {
    ok: true,
    input: {
      name,
      type: typeKey(draft.type),
      basis: draft.basis,
      typicalActiveKcal: kcal ?? 0,
      typicalDurationMin: minutes ?? null,
      aliases: kept?.aliases ?? null,
    },
  };
}

export interface MealDraft {
  name: string;
  mealSlot: MealSlot | '';
  items: { description: string; kcal: string; kept?: MealItem }[];
}

export function mealDraft(meal?: Partial<MealInput>): MealDraft {
  const items = (meal?.items ?? []).map((item) => ({
    description: item.description,
    kcal: numberText(item.kcal),
    kept: item,
  }));
  return {
    name: meal?.name ?? '',
    mealSlot: meal?.mealSlot ?? '',
    items: items.length ? items : [{ description: '', kcal: '' }],
  };
}

/** A meal from a draft. Each item keeps what the editor doesn't show: its food, amount and macros. */
export function mealInput(draft: MealDraft): Checked<MealInput> {
  const problems: Record<string, string> = {};
  const name = draft.name.trim();
  if (!name) problems.name = 'Give the meal a name.';
  const items: MealItem[] = [];
  draft.items.forEach((row, index) => {
    const description = row.description.trim();
    if (!description) return;
    const kcal = parseNumber(row.kcal, 0, 20000);
    if (kcal === undefined) problems[`item${index}`] = 'kcal is from 0 to 20,000.';
    items.push({ ...(row.kept ?? {}), description, kcal: kcal ?? null });
  });
  if (!items.length) problems.items = 'Add at least one thing in it.';
  if (Object.keys(problems).length) return { ok: false, problems };
  return { ok: true, input: { name, mealSlot: draft.mealSlot || null, items } };
}

/** A suggested food, as a new food to save: per serving, with the numbers it was logged with. */
export function suggestedFood(suggestion: FoodSuggestion): Partial<FoodInput> {
  const food = suggestion.example?.food;
  return {
    name: suggestion.description,
    basis: 'PER_SERVING',
    kcal: food?.kcal ?? undefined,
    proteinG: food?.proteinG,
    carbsG: food?.carbsG,
    fatG: food?.fatG,
    fibreG: food?.fibreG,
    sugarG: food?.sugarG,
    alcoholStd: food?.alcoholStd,
    provenance: 'ESTIMATED',
  };
}
