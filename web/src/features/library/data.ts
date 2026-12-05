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
  exercises: ['library', 'exercises'] as const,
  exerciseDuplicates: ['library', 'exercises', 'duplicates'] as const,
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

/** The unit a food per 100 g or per 100 ml is measured in, for its serve; none for any other basis. */
export function measuredBy(basis: string | undefined): 'g' | 'ml' | undefined {
  return basis === 'PER_100G' ? 'g' : basis === 'PER_100ML' ? 'ml' : undefined;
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
  /** A food per 100 g or per 100 ml: its standard serve, in g or ml (D76). */
  serveSize: string;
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
    serveSize: numberText(food?.serveSize),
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
    serveSize: null,
    aliases: kept?.aliases ?? null,
    provenance: draft.provenance,
  };
  const alcohol = parseNumber(draft.alcoholStd, 0, 100);
  if (alcohol === undefined) problems.alcoholStd = 'From 0 to 100 standard drinks.';
  input.alcoholStd = alcohol ?? null;
  if (measuredBy(draft.basis)) {
    const serve = parseNumber(draft.serveSize, 0.1, 10000);
    if (serve === undefined) problems.serveSize = 'From 0.1 to 10,000.';
    input.serveSize = serve ?? null;
  }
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

/**
 * A suggested food, as a new food to save: worked out per 100 g, 100 ml, piece or serving by the
 * server when it could be, otherwise per serving with the numbers it was logged with.
 */
export function suggestedFood(suggestion: FoodSuggestion): Partial<FoodInput> {
  if (suggestion.food) {
    const f = suggestion.food;
    return { ...f, aliases: f.aliases ?? [], provenance: f.provenance ?? 'ESTIMATED' };
  }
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

// --- Exercises ---

export type Exercise = Schemas['ExerciseItem'];
export type ExerciseInput = Schemas['UpdateExerciseRequest'];
export type Equipment = NonNullable<Exercise['equipment']>;

/** Your exercises, archived ones left out (FR-TRN-02). */
export function useExercises() {
  return useQuery({
    queryKey: libraryKeys.exercises,
    queryFn: async () => data(await api.GET('/api/v1/exercises')).exercises ?? [],
  });
}

/** Groups of exercises that look like the same one, to offer a merge (FR-TRN-02). */
export function useExerciseDuplicates() {
  return useQuery({
    queryKey: libraryKeys.exerciseDuplicates,
    queryFn: async () =>
      (data(await api.GET('/api/v1/exercises/duplicates')).groups ?? []).map((g) => g.exercises ?? []),
  });
}

/**
 * Merges one exercise into another: its sets, history and records move there (FR-TRN-02). Gives
 * the exercise kept and the merge, to undo it.
 */
export async function mergeExercise(
  id: string,
  intoId: string,
): Promise<{ exercise?: Exercise; mergeId?: string }> {
  return data(await api.POST('/api/v1/exercises/{id}/merge', { params: { path: { id } }, body: { intoId } }));
}

export const EQUIPMENT: { value: Equipment; label: string }[] = [
  { value: 'BARBELL', label: 'Barbell' },
  { value: 'DUMBBELL', label: 'Dumbbell' },
  { value: 'MACHINE', label: 'Machine' },
  { value: 'CABLE', label: 'Cable' },
  { value: 'SMITH', label: 'Smith machine' },
  { value: 'BODYWEIGHT', label: 'Bodyweight' },
  { value: 'OTHER', label: 'Other' },
];

export function equipmentLabel(value: string | undefined): string {
  return EQUIPMENT.find((e) => e.value === value)?.label ?? '';
}

const RECORDS: Record<string, string> = {
  WEIGHT: 'weight',
  REPS: 'reps',
  TIME: 'time',
  DISTANCE: 'distance',
  COUNT: 'count',
  NUMBER: 'a number',
  DONE: 'done',
};

/** What a set records, in words: "weight × reps", "time". */
export function recordsLabel(records: string[] | undefined, unit?: string | null): string {
  const words = (records ?? []).map((r) => (r === 'NUMBER' && unit ? unit : (RECORDS[r] ?? r.toLowerCase())));
  return words.join(' × ');
}

/** The muscles an exercise works, the main ones first. */
export function musclesLabel(exercise: Pick<Exercise, 'muscles'>): { primary: string; secondary: string } {
  const names = (role: string) =>
    (exercise.muscles ?? [])
      .filter((m) => m.role === role)
      .map((m) => m.name)
      .join(', ');
  return { primary: names('PRIMARY'), secondary: names('SECONDARY') };
}

/** Rest in seconds as it reads: "90 s", "2 min", "2:30". */
export function restLabel(seconds: number | undefined): string {
  if (seconds == null) return '';
  if (seconds < 60) return `${seconds} s`;
  const minutes = Math.floor(seconds / 60);
  const rest = seconds % 60;
  return rest ? `${minutes}:${String(rest).padStart(2, '0')}` : `${minutes} min`;
}

export interface ExerciseDraft {
  name: string;
  equipment: Equipment;
  rest: string;
  step: string;
}

export function exerciseDraft(exercise?: Exercise): ExerciseDraft {
  return {
    name: exercise?.name ?? '',
    equipment: exercise?.equipment ?? 'OTHER',
    rest: numberText(exercise?.defaultRestSeconds),
    step: numberText(exercise?.weightStep),
  };
}

/** Only what changed is sent, so the muscles, weight rule and records are left as they are. */
export function exerciseInput(draft: ExerciseDraft, exercise?: Exercise): Checked<ExerciseInput> {
  const problems: Record<string, string> = {};
  const name = draft.name.trim();
  if (!name) problems.name = 'Give it a name.';
  else if (name.length > 80) problems.name = 'At most 80 characters.';
  const rest = parseNumber(draft.rest, 0, 900);
  if (rest == null || !Number.isInteger(rest)) problems.rest = 'Rest is 0 to 900 seconds.';
  const step = parseNumber(draft.step, 0.01, 100);
  const usesWeight = (exercise?.records ?? ['WEIGHT']).includes('WEIGHT');
  if (usesWeight && step == null) problems.step = 'The step is more than 0 and up to 100.';
  if (step === undefined) problems.step = 'The step is more than 0 and up to 100.';
  if (Object.keys(problems).length) return { ok: false, problems };
  const input: ExerciseInput = {};
  if (name !== exercise?.name) input.name = name;
  if (draft.equipment !== exercise?.equipment) input.equipment = draft.equipment;
  if (rest !== exercise?.defaultRestSeconds) input.defaultRestSeconds = rest!;
  if (step != null && step !== exercise?.weightStep) input.weightStep = step;
  return { ok: true, input };
}
