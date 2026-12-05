import { useId, useMemo, type InputHTMLAttributes } from 'react';
import { Link } from 'react-router';
import { Minus, Plus } from 'lucide-react';
import { api, ApiError, data } from '../../api/client';
import type { components } from '../../api/schema';
import { useExerciseSummaries } from '../train/data';
import { exercisePath } from '../train/exercisePath';
import { set, shortDay } from '../train/format';
import { symbol, typedOf, unitOf } from '../train/units';
import { Button } from '../../ui/Button';
import { IconButton } from '../../ui/IconButton';
import { oneDp, whole } from '../../lib/format';
import {
  ACTIVITY_BASES,
  activityDraft,
  EQUIPMENT,
  equipmentLabel,
  exerciseDraft,
  exerciseInput,
  musclesLabel,
  recordsLabel,
  restLabel,
  useExercises,
  type Exercise,
  type ExerciseDraft,
  type ExerciseInput,
  activityInput,
  basisLabel,
  measuredBy,
  FOOD_BASES,
  foodDraft,
  foodInput,
  LEARNED_FROM,
  lastUsed,
  matches,
  MEAL_SLOTS,
  mealDraft,
  mealInput,
  PROVENANCE,
  slotLabel,
  typeLabel,
  useActivities,
  useFoods,
  useMeals,
  type Activity,
  type ActivityDraft,
  type ActivityInput,
  type Food,
  type FoodDraft,
  type FoodInput,
  type Meal,
  type MealDraft,
  type MealInput,
} from './data';
import { LibraryTable, type Column, type EditorProps, type Start } from './LibraryTable';
import { ExerciseMerge } from './ExerciseMerge';
import styles from './Library.module.css';

function Field({ invalid, ...rest }: InputHTMLAttributes<HTMLInputElement> & { invalid?: boolean }) {
  return <input className={styles.cellInput} aria-invalid={invalid || undefined} {...rest} />;
}

const used = <T extends { useCount?: number; lastUsedAt?: string | null }>(): Column<T>[] => [
  {
    key: 'useCount',
    label: 'Used',
    numeric: true,
    sort: (row) => row.useCount ?? 0,
    cell: (row) => whole(row.useCount ?? 0),
    text: (row) => String(row.useCount ?? 0),
  },
  {
    key: 'lastUsedAt',
    label: 'Last used',
    sort: (row) => row.lastUsedAt ?? null,
    cell: (row) => <span className="muted">{lastUsed(row.lastUsedAt)}</span>,
    text: (row) => row.lastUsedAt?.slice(0, 10) ?? '',
  },
];

const plain = (value: number | null | undefined) => (value == null ? '' : String(value));

// --- Foods ---

const GRAMS = [
  ['proteinG', 'Protein'],
  ['carbsG', 'Carbs'],
  ['fatG', 'Fat'],
  ['fibreG', 'Fibre'],
  ['sugarG', 'Sugar'],
] as const;

const FOOD_COLUMNS: Column<Food>[] = [
  {
    key: 'name',
    label: 'Food',
    sort: (f) => f.name,
    cell: (f) => (
      <span className={styles.nameCell}>
        {f.name}
        {f.servingNote && <span className="caption muted">{f.servingNote}</span>}
      </span>
    ),
    text: (f) => f.name ?? '',
  },
  {
    key: 'basis',
    label: 'Per',
    cell: (f) => (
      <span className={styles.nameCell}>
        {basisLabel(f.basis)}
        {serveText(f) && <span className="caption muted">{serveText(f)}</span>}
      </span>
    ),
    text: (f) => basisLabel(f.basis),
  },
  {
    key: 'kcal',
    label: 'kcal',
    numeric: true,
    sort: (f) => f.kcal,
    cell: (f) => whole(f.kcal),
    text: (f) => plain(f.kcal),
  },
  ...GRAMS.map(([key, label]): Column<Food> => ({
    key,
    label,
    unit: 'g',
    numeric: true,
    sort: (f) => f[key],
    cell: (f) => oneDp(f[key]),
    text: (f) => plain(f[key]),
  })),
  {
    key: 'alcoholStd',
    label: 'Alcohol',
    unit: 'standard drinks',
    numeric: true,
    sort: (f) => f.alcoholStd,
    cell: (f) => oneDp(f.alcoholStd),
    text: (f) => plain(f.alcoholStd),
  },
  {
    key: 'provenance',
    label: 'Numbers',
    sort: (f) => f.provenance,
    cell: (f) => <span className="muted">{PROVENANCE[f.provenance ?? ''] ?? ''}</span>,
    text: (f) => PROVENANCE[f.provenance ?? ''] ?? '',
  },
  ...used<Food>(),
];

/** A food's standard serve, as the Per column shows it: "serve 250 ml" (D76). */
function serveText(f: Food): string {
  const unit = measuredBy(f.basis);
  return unit && f.serveSize != null ? `serve ${plain(f.serveSize)} ${unit}` : '';
}

function FoodEditor({ draft, set, problems }: EditorProps<FoodDraft>) {
  const unit = measuredBy(draft.basis);
  return (
    <>
      <th scope="row">
        <div className={styles.stack}>
          <Field
            aria-label="Name"
            value={draft.name}
            maxLength={120}
            invalid={!!problems.name}
            autoFocus
            onChange={(e) => set({ name: e.target.value })}
          />
          <Field
            aria-label="What one serving is"
            placeholder={unit ? 'One serve is called… (optional)' : 'One serving is… (optional)'}
            value={draft.servingNote}
            maxLength={120}
            onChange={(e) => set({ servingNote: e.target.value })}
          />
        </div>
      </th>
      <td>
        <div className={styles.stack}>
          <select
            className={styles.cellInput}
            aria-label="Numbers are per"
            value={draft.basis}
            onChange={(e) => set({ basis: e.target.value as FoodDraft['basis'] })}
          >
            {FOOD_BASES.map((b) => (
              <option key={b.value} value={b.value}>
                {b.label}
              </option>
            ))}
          </select>
          {unit && (
            <Field
              aria-label={`One serve, ${unit}`}
              placeholder={`Serve, ${unit}`}
              inputMode="decimal"
              className={`${styles.cellInput} ${styles.numInput}`}
              value={draft.serveSize}
              invalid={!!problems.serveSize}
              onChange={(e) => set({ serveSize: e.target.value })}
            />
          )}
        </div>
      </td>
      <td className={styles.num}>
        <Field
          aria-label="kcal"
          inputMode="decimal"
          className={`${styles.cellInput} ${styles.numInput}`}
          value={draft.kcal}
          invalid={!!problems.kcal}
          onChange={(e) => set({ kcal: e.target.value })}
        />
      </td>
      {GRAMS.map(([key, label]) => (
        <td key={key} className={styles.num}>
          <Field
            aria-label={`${label} g`}
            inputMode="decimal"
            className={`${styles.cellInput} ${styles.numInput}`}
            value={draft[key]}
            invalid={!!problems[key]}
            onChange={(e) => set({ [key]: e.target.value })}
          />
        </td>
      ))}
      <td className={styles.num}>
        <Field
          aria-label="Standard drinks"
          inputMode="decimal"
          className={`${styles.cellInput} ${styles.numInput}`}
          value={draft.alcoholStd}
          invalid={!!problems.alcoholStd}
          onChange={(e) => set({ alcoholStd: e.target.value })}
        />
      </td>
      <td colSpan={3} className="caption muted">
        Blank means not known, never zero.
      </td>
    </>
  );
}

export function FoodsTable({
  search,
  start,
  onStarted,
}: {
  search: string;
  start?: Start<Food, FoodDraft> | null;
  onStarted?: () => void;
}) {
  const foods = useFoods();
  return (
    <LibraryTable<Food, FoodDraft, FoodInput>
      title="Foods"
      noun="food"
      rows={foods.data}
      pending={foods.isPending}
      failed={foods.isError}
      empty="No foods yet. Foods you save log with one tap, and scale to any amount without asking the coach."
      search={search}
      matches={(f, s) => matches(s, f.name, f.aliases)}
      columns={FOOD_COLUMNS}
      defaultSort={{ column: 'useCount', descending: true }}
      id={(f) => f.id!}
      name={(f) => f.name ?? 'this food'}
      toDraft={(f) => foodDraft(f)}
      check={(draft, f) => foodInput(draft, f)}
      save={async (body, id, row) =>
        id
          ? data(
              await api.PUT('/api/v1/library/foods/{id}', {
                params: { path: { id } },
                body: { ...body, expectedVersion: row?.version },
              }),
            )
          : data(await api.POST('/api/v1/library/foods', { body }))
      }
      archive={async (id, row) => {
        const { error, response } = await api.DELETE('/api/v1/library/foods/{id}', {
          params: { path: { id }, query: { expectedVersion: row.version } },
        });
        if (!response.ok) throw new ApiError(response.status, error);
      }}
      editor={(props) => <FoodEditor {...props} />}
      start={start}
      onStarted={onStarted}
      fileName="relentless-foods"
      note="kcal and grams are per the amount in Per"
    />
  );
}

// --- Activities ---

const ACTIVITY_COLUMNS: Column<Activity>[] = [
  { key: 'name', label: 'Activity', sort: (a) => a.name, cell: (a) => a.name, text: (a) => a.name ?? '' },
  {
    key: 'type',
    label: 'Type',
    sort: (a) => typeLabel(a.type),
    cell: (a) => typeLabel(a.type),
    text: (a) => typeLabel(a.type),
  },
  { key: 'basis', label: 'Per', cell: (a) => basisLabel(a.basis), text: (a) => basisLabel(a.basis) },
  {
    key: 'typicalActiveKcal',
    label: 'Active kcal',
    numeric: true,
    sort: (a) => a.typicalActiveKcal,
    cell: (a) => whole(a.typicalActiveKcal),
    text: (a) => plain(a.typicalActiveKcal),
  },
  {
    key: 'typicalDurationMin',
    label: 'Minutes',
    numeric: true,
    sort: (a) => a.typicalDurationMin,
    cell: (a) => whole(a.typicalDurationMin),
    text: (a) => plain(a.typicalDurationMin),
  },
  {
    key: 'learnedFrom',
    label: 'Learned',
    sort: (a) => a.learnedFrom,
    cell: (a) => (
      <span className="muted">
        {LEARNED_FROM[a.learnedFrom ?? ''] ?? ''}
        {(a.samples ?? 0) > 1 && `, ${a.samples} times`}
      </span>
    ),
    text: (a) => LEARNED_FROM[a.learnedFrom ?? ''] ?? '',
  },
  ...used<Activity>(),
];

function ActivityEditor({ draft, set, problems, types }: EditorProps<ActivityDraft> & { types: string[] }) {
  const list = useId();
  return (
    <>
      <th scope="row">
        <Field
          aria-label="Name"
          value={draft.name}
          maxLength={120}
          invalid={!!problems.name}
          autoFocus
          onChange={(e) => set({ name: e.target.value })}
        />
      </th>
      <td>
        <Field
          aria-label="Type"
          placeholder="Type"
          list={list}
          value={draft.type}
          maxLength={40}
          onChange={(e) => set({ type: e.target.value })}
        />
        <datalist id={list}>
          {types.map((t) => (
            <option key={t} value={t} />
          ))}
        </datalist>
      </td>
      <td>
        <select
          className={styles.cellInput}
          aria-label="Numbers are per"
          value={draft.basis}
          onChange={(e) => set({ basis: e.target.value as ActivityDraft['basis'] })}
        >
          {ACTIVITY_BASES.map((b) => (
            <option key={b.value} value={b.value}>
              {b.label}
            </option>
          ))}
        </select>
      </td>
      <td className={styles.num}>
        <Field
          aria-label="Typical active kcal"
          inputMode="decimal"
          className={`${styles.cellInput} ${styles.numInput}`}
          value={draft.typicalActiveKcal}
          invalid={!!problems.typicalActiveKcal}
          onChange={(e) => set({ typicalActiveKcal: e.target.value })}
        />
      </td>
      <td className={styles.num}>
        <Field
          aria-label="Typical minutes"
          inputMode="decimal"
          placeholder="Optional"
          className={`${styles.cellInput} ${styles.numInput}`}
          value={draft.typicalDurationMin}
          invalid={!!problems.typicalDurationMin}
          onChange={(e) => set({ typicalDurationMin: e.target.value })}
        />
      </td>
      <td colSpan={3} />
    </>
  );
}

export function ActivitiesTable({ search }: { search: string }) {
  const activities = useActivities();
  const types = [...new Set((activities.data ?? []).map((a) => typeLabel(a.type)))].sort();
  return (
    <LibraryTable<Activity, ActivityDraft, ActivityInput>
      title="Activities"
      noun="activity"
      rows={activities.data}
      pending={activities.isPending}
      failed={activities.isError}
      empty="No activities yet. Save the things you do often, with their usual burn, to log them in one tap."
      search={search}
      matches={(a, s) => matches(s, a.name, [...(a.aliases ?? []), typeLabel(a.type)])}
      columns={ACTIVITY_COLUMNS}
      defaultSort={{ column: 'useCount', descending: true }}
      id={(a) => a.id!}
      name={(a) => a.name ?? 'this activity'}
      toDraft={(a) => activityDraft(a)}
      check={(draft, a) => activityInput(draft, a)}
      save={async (body, id, row) =>
        id
          ? data(
              await api.PUT('/api/v1/library/activities/{id}', {
                params: { path: { id } },
                body: { ...body, expectedVersion: row?.version },
              }),
            )
          : data(await api.POST('/api/v1/library/activities', { body }))
      }
      archive={async (id, row) => {
        const { error, response } = await api.DELETE('/api/v1/library/activities/{id}', {
          params: { path: { id }, query: { expectedVersion: row.version } },
        });
        if (!response.ok) throw new ApiError(response.status, error);
      }}
      editor={(props) => <ActivityEditor {...props} types={types} />}
      fileName="relentless-activities"
      note="active kcal is per session or per hour"
    />
  );
}

// --- Meals ---

const MEAL_COLUMNS: Column<Meal>[] = [
  {
    key: 'name',
    label: 'Meal',
    sort: (m) => m.name,
    cell: (m) => (
      <span className={styles.nameCell}>
        {m.name}
        <span className="caption muted">{(m.items ?? []).map((i) => i.description).join(', ')}</span>
      </span>
    ),
    text: (m) => m.name ?? '',
  },
  {
    key: 'mealSlot',
    label: 'When',
    sort: (m) => MEAL_SLOTS.findIndex((s) => s.value === m.mealSlot),
    cell: (m) => slotLabel(m.mealSlot),
    text: (m) => slotLabel(m.mealSlot),
  },
  {
    key: 'items',
    label: 'Items',
    numeric: true,
    sort: (m) => m.items?.length ?? 0,
    cell: (m) => m.items?.length ?? 0,
    text: (m) => String(m.items?.length ?? 0),
  },
  {
    key: 'kcal',
    label: 'kcal',
    numeric: true,
    sort: (m) => m.kcal,
    cell: (m) => whole(m.kcal),
    text: (m) => plain(m.kcal),
  },
  ...used<Meal>(),
];

function MealEditor({ draft, set, problems }: EditorProps<MealDraft>) {
  const setItem = (index: number, patch: Partial<MealDraft['items'][number]>) =>
    set({ items: draft.items.map((item, i) => (i === index ? { ...item, ...patch } : item)) });
  return (
    <td colSpan={MEAL_COLUMNS.length}>
      <div className={styles.mealEditor}>
        <div className={styles.mealHead}>
          <Field
            aria-label="Meal name"
            placeholder="Name"
            value={draft.name}
            maxLength={120}
            invalid={!!problems.name}
            autoFocus
            onChange={(e) => set({ name: e.target.value })}
          />
          <select
            className={styles.cellInput}
            aria-label="When"
            value={draft.mealSlot}
            onChange={(e) => set({ mealSlot: e.target.value as MealDraft['mealSlot'] })}
          >
            <option value="">Any time</option>
            {MEAL_SLOTS.map((s) => (
              <option key={s.value} value={s.value}>
                {s.label}
              </option>
            ))}
          </select>
        </div>
        <span className="label">In the meal</span>
        <ol className={styles.mealItems}>
          {draft.items.map((item, index) => (
            <li key={index}>
              <Field
                aria-label={`Item ${index + 1}`}
                placeholder="What it is, and how much"
                value={item.description}
                maxLength={200}
                onChange={(e) => setItem(index, { description: e.target.value })}
              />
              <Field
                aria-label={`Item ${index + 1} kcal`}
                placeholder="kcal"
                inputMode="decimal"
                className={`${styles.cellInput} ${styles.numInput}`}
                value={item.kcal}
                invalid={!!problems[`item${index}`]}
                onChange={(e) => setItem(index, { kcal: e.target.value })}
              />
              <IconButton
                label={`Remove item ${index + 1}`}
                disabled={draft.items.length === 1}
                onClick={() => set({ items: draft.items.filter((_, i) => i !== index) })}
              >
                <Minus aria-hidden />
              </IconButton>
            </li>
          ))}
        </ol>
        <div>
          <Button
            variant="ghost"
            icon={<Plus aria-hidden />}
            disabled={draft.items.length >= 30}
            onClick={() => set({ items: [...draft.items, { description: '', kcal: '' }] })}
          >
            Add an item
          </Button>
        </div>
      </div>
    </td>
  );
}

export function MealsTable({
  search,
  start,
  onStarted,
}: {
  search: string;
  start?: Start<Meal, MealDraft> | null;
  onStarted?: () => void;
}) {
  const meals = useMeals();
  return (
    <LibraryTable<Meal, MealDraft, MealInput>
      title="Meals"
      noun="meal"
      rows={meals.data}
      pending={meals.isPending}
      failed={meals.isError}
      empty="No meals yet. Save foods you eat together, like a usual breakfast, to log them in one tap."
      search={search}
      matches={(m, s) =>
        matches(
          s,
          m.name,
          (m.items ?? []).map((i) => i.description),
        )
      }
      columns={MEAL_COLUMNS}
      defaultSort={{ column: 'useCount', descending: true }}
      id={(m) => m.id!}
      name={(m) => m.name ?? 'this meal'}
      toDraft={(m) => mealDraft(m)}
      check={(draft) => mealInput(draft)}
      save={async (body, id, row) =>
        id
          ? data(
              await api.PUT('/api/v1/library/meals/{id}', {
                params: { path: { id } },
                body: { ...body, expectedVersion: row?.version },
              }),
            )
          : data(await api.POST('/api/v1/library/meals', { body }))
      }
      archive={async (id, row) => {
        const { error, response } = await api.DELETE('/api/v1/library/meals/{id}', {
          params: { path: { id }, query: { expectedVersion: row.version } },
        });
        if (!response.ok) throw new ApiError(response.status, error);
      }}
      editor={(props) => <MealEditor {...props} />}
      start={start}
      onStarted={onStarted}
      fileName="relentless-meals"
    />
  );
}

// --- Exercises ---

type ExerciseSummary = components['schemas']['ExerciseSummary'];

/**
 * Your exercises' columns: the name opens its page (FR-TRN-47), then its history at a glance (last
 * done, its best set that day, sessions), then what it is.
 */
function exerciseColumns(summaries: Map<string, ExerciseSummary> | undefined): Column<Exercise>[] {
  const of = (e: Exercise) => summaries?.get(e.id!);
  const best = (e: Exercise) => {
    const b = of(e)?.lastBest;
    if (!b) return '';
    // As typed, with its unit when that isn't the exercise's (FR-TRN-49).
    const typed = typedOf(b);
    return set(typed.amount, b.reps, typed.unit === unitOf(e.weightUnit) ? undefined : symbol(typed.unit));
  };
  return [
    {
      key: 'name',
      label: 'Exercise',
      sort: (e) => e.name,
      cell: (e) => (
        <span className={styles.nameCell}>
          <Link to={exercisePath(e.id!)} className={styles.nameLink}>
            {e.name}
          </Link>
          {(e.aliases ?? []).length > 0 && <span className="caption muted">{e.aliases!.join(', ')}</span>}
        </span>
      ),
      text: (e) => e.name ?? '',
    },
    {
      key: 'lastDone',
      label: 'Last done',
      sort: (e) => of(e)?.lastDone,
      cell: (e) => (of(e)?.lastDone ? shortDay(of(e)!.lastDone) : <span className="muted">Not yet</span>),
      text: (e) => of(e)?.lastDone ?? '',
    },
    {
      key: 'bestSet',
      label: 'Best set',
      cell: (e) => best(e) || <span className="muted">–</span>,
      text: best,
    },
    {
      key: 'sessions',
      label: 'Sessions',
      numeric: true,
      sort: (e) => of(e)?.sessions ?? 0,
      cell: (e) => of(e)?.sessions ?? 0,
      text: (e) => String(of(e)?.sessions ?? 0),
    },
    {
      key: 'equipment',
      label: 'Equipment',
      sort: (e) => equipmentLabel(e.equipment),
      cell: (e) => equipmentLabel(e.equipment),
      text: (e) => equipmentLabel(e.equipment),
    },
    {
      key: 'muscles',
      label: 'Muscles',
      sort: (e) => musclesLabel(e).primary || null,
      cell: (e) => {
        const { primary, secondary } = musclesLabel(e);
        return (
          <span className={styles.nameCell}>
            {primary || <span className="muted">Not set</span>}
            {secondary && <span className="caption muted">{secondary}</span>}
          </span>
        );
      },
      text: (e) => [musclesLabel(e).primary, musclesLabel(e).secondary].filter(Boolean).join('; '),
    },
    {
      key: 'records',
      label: 'Records',
      cell: (e) => <span className="muted">{recordsLabel(e.records, e.unit)}</span>,
      text: (e) => recordsLabel(e.records, e.unit),
    },
    {
      key: 'defaultRestSeconds',
      label: 'Rest',
      unit: 'seconds',
      numeric: true,
      sort: (e) => e.defaultRestSeconds,
      cell: (e) => restLabel(e.defaultRestSeconds),
      text: (e) => plain(e.defaultRestSeconds),
    },
    {
      key: 'weightStep',
      label: 'Step',
      numeric: true,
      sort: (e) => e.weightStep,
      cell: (e) =>
        (e.records ?? []).includes('WEIGHT') ? (
          `${oneDp(e.weightStep)} ${symbol(unitOf(e.weightUnit))}`
        ) : (
          <span className="muted">–</span>
        ),
      text: (e) => plain(e.weightStep),
    },
  ];
}

function ExerciseEditor({ draft, set, problems, row }: EditorProps<ExerciseDraft> & { row?: Exercise }) {
  const { primary, secondary } = musclesLabel(row ?? { muscles: [] });
  const weighted = (row?.records ?? ['WEIGHT']).includes('WEIGHT');
  return (
    <>
      <th scope="row">
        <Field
          aria-label="Name"
          value={draft.name}
          maxLength={80}
          invalid={!!problems.name}
          autoFocus
          onChange={(e) => set({ name: e.target.value })}
        />
      </th>
      <td colSpan={3}>
        <span className="caption muted">Its history stays as it is</span>
      </td>
      <td>
        <select
          className={styles.cellInput}
          aria-label="Equipment"
          value={draft.equipment}
          onChange={(e) => set({ equipment: e.target.value as ExerciseDraft['equipment'] })}
        >
          {EQUIPMENT.map((e) => (
            <option key={e.value} value={e.value}>
              {e.label}
            </option>
          ))}
        </select>
      </td>
      <td>
        <span className="muted">{[primary, secondary].filter(Boolean).join('; ') || 'Not set'}</span>
      </td>
      <td>
        <span className="muted">{recordsLabel(row?.records, row?.unit)}</span>
      </td>
      <td>
        <Field
          aria-label="Rest, seconds"
          inputMode="numeric"
          value={draft.rest}
          invalid={!!problems.rest}
          onChange={(e) => set({ rest: e.target.value })}
        />
      </td>
      <td>
        {weighted ? (
          <Field
            aria-label="Weight step"
            inputMode="decimal"
            value={draft.step}
            invalid={!!problems.step}
            onChange={(e) => set({ step: e.target.value })}
          />
        ) : (
          <span className="muted">–</span>
        )}
      </td>
    </>
  );
}

/**
 * Your exercises (FR-TRN-02, FR-TRN-47): most recently done first, each name opening its page; name,
 * equipment, rest and the weight step edited in place, with duplicates compared and merged above. The
 * muscles, the weight rule and what a set records stay as they are; new exercises are added
 * where their muscles are picked, in the app or the block builder.
 */
export function ExercisesTable({ search }: { search: string }) {
  const exercises = useExercises();
  const summaries = useExerciseSummaries();
  const columns = useMemo(() => exerciseColumns(summaries.data), [summaries.data]);
  const byId = new Map((exercises.data ?? []).map((e) => [e.id!, e]));
  return (
    <>
      {(exercises.data ?? []).length > 1 && <ExerciseMerge />}
      <LibraryTable<Exercise, ExerciseDraft & { id?: string }, ExerciseInput>
        title="Exercises"
        noun="exercise"
        rows={exercises.data}
        pending={exercises.isPending}
        failed={exercises.isError}
        empty="No exercises yet. They’re added as you build a block or log a session."
        search={search}
        matches={(e, s) =>
          matches(s, e.name, [...(e.aliases ?? []), ...(e.muscles ?? []).map((m) => m.name ?? '')])
        }
        columns={columns}
        defaultSort={{ column: 'lastDone', descending: true }}
        id={(e) => e.id!}
        name={(e) => e.name ?? 'this exercise'}
        toDraft={(e) => ({ ...exerciseDraft(e), id: e?.id })}
        check={(draft, e) => exerciseInput(draft, e)}
        save={async (body, id) =>
          data(await api.PATCH('/api/v1/exercises/{id}', { params: { path: { id: id! } }, body }))
        }
        archive={async (id) => {
          const { error, response } = await api.DELETE('/api/v1/exercises/{id}', {
            params: { path: { id } },
          });
          if (!response.ok) throw new ApiError(response.status, error);
        }}
        editor={(props) => (
          <ExerciseEditor {...props} row={props.draft.id ? byId.get(props.draft.id) : undefined} />
        )}
        fileName="relentless-exercises"
        note="rest in seconds"
        noAdd
      />
    </>
  );
}
