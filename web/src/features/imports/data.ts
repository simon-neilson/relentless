import { useQuery } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';
import type { Entry } from '../../api/types';

type Schemas = components['schemas'];
export type DraftSummary = Schemas['DraftSummary'];
export type DraftView = Schemas['DraftView'];
export type DraftDay = Schemas['DraftDay'];
export type DraftItem = Schemas['DraftItemView'];
export type DraftItemChange = Schemas['DraftItemChange'];
export type UpdateDraftRequest = Schemas['UpdateDraftRequest'];
export type DraftProposal = Schemas['DraftProposal'];
export type EntryInput = Schemas['EntryInput'];
export type ImportSummary = Schemas['ImportSummary'];
export type SheetRows = Schemas['ImportSheetRows'];
export type RequestProgress = Schemas['RequestProgress'];
export type MealSlot = NonNullable<NonNullable<EntryInput['food']>['mealSlot']>;

export const importKeys = {
  drafts: ['drafts'] as const,
  draft: (id: string) => ['drafts', id] as const,
  imports: ['imports'] as const,
  rows: (id: string, sheet: string | null) => ['imports', id, 'rows', sheet] as const,
};

export function useDrafts() {
  return useQuery({
    queryKey: importKeys.drafts,
    queryFn: async () => data(await api.GET('/api/v1/drafts')).drafts ?? [],
  });
}

export function useDraft(id: string) {
  return useQuery({
    queryKey: importKeys.draft(id),
    queryFn: async () => data(await api.GET('/api/v1/drafts/{id}', { params: { path: { id } } })),
  });
}

export function useImports() {
  return useQuery({
    queryKey: importKeys.imports,
    queryFn: async () => data(await api.GET('/api/v1/imports')).imports ?? [],
  });
}

/** The file's rows beside an imported draft, each with the reference its items carry. */
export function useSheetRows(importId: string | null | undefined, sheet: string | null) {
  return useQuery({
    queryKey: importKeys.rows(importId ?? '', sheet),
    enabled: importId != null,
    queryFn: async () =>
      data(
        await api.GET('/api/v1/imports/{id}/rows', {
          params: { path: { id: importId! }, query: sheet ? { sheet } : {} },
        }),
      ),
  });
}

export const ORIGIN: Record<string, string> = {
  IMPORT: 'From a file',
  BACKFILL: 'Filled-in days',
  PHOTO: 'From a photo',
};

export const STATUS: Record<string, string> = {
  INCLUDED: 'To save',
  EXCLUDED: 'Left out',
  COMMITTED: 'Saved',
};

export const IMPORT_STATUS: Record<string, string> = {
  NEEDS_MAPPING: 'Needs its columns matched',
  MAPPED: 'Ready to run',
  QUEUED: 'Waiting to run',
  RUNNING: 'Running',
  READY: 'Draft ready',
  FAILED: 'Failed',
};

export const MEAL_SLOTS: { value: MealSlot; label: string }[] = [
  { value: 'BREAKFAST', label: 'Breakfast' },
  { value: 'LUNCH', label: 'Lunch' },
  { value: 'DINNER', label: 'Dinner' },
  { value: 'SNACK', label: 'Snack' },
  { value: 'DRINK', label: 'Drink' },
];

/** A draft item's entry, shaped as a logged one so it gets the same badge and figure. */
export function asEntry(item: DraftItem, origin: string | undefined): Entry {
  const entry = item.entry;
  return {
    ...entry,
    source: origin === 'BACKFILL' ? 'BACKFILL' : origin === 'PHOTO' ? 'PHOTO' : 'IMPORT',
  } as unknown as Entry;
}

export interface Row {
  item: DraftItem;
  day: DraftDay;
}

/** Every item, day by day, in the draft's order. */
export function rowsOf(draft: DraftView | undefined): Row[] {
  return (draft?.days ?? []).flatMap((day) => (day.items ?? []).map((item) => ({ item, day })));
}

export type StatusFilter = 'all' | 'INCLUDED' | 'EXCLUDED' | 'COMMITTED';
export type KindFilter = 'all' | 'FOOD' | 'ACTIVITY' | 'MEASUREMENT';

export function filterRows(rows: Row[], status: StatusFilter, kind: KindFilter): Row[] {
  return rows.filter(
    (r) => (status === 'all' || r.item.status === status) && (kind === 'all' || r.item.entry?.kind === kind),
  );
}

/**
 * The ids ticked after a click: alone it toggles one; with shift it ticks the run from the last
 * clicked row to this one, in the order shown.
 */
export function tick(
  ticked: ReadonlySet<string>,
  shown: string[],
  id: string,
  anchor: string | null,
  shift: boolean,
): Set<string> {
  const next = new Set(ticked);
  const from = anchor == null ? -1 : shown.indexOf(anchor);
  const to = shown.indexOf(id);
  if (shift && from >= 0 && to >= 0) {
    const [a, b] = from < to ? [from, to] : [to, from];
    // The run takes the clicked row's new state, as a single click would give it.
    const on = !ticked.has(id);
    for (const one of shown.slice(a, b + 1)) {
      if (on) next.add(one);
      else next.delete(one);
    }
    return next;
  }
  if (next.has(id)) next.delete(id);
  else next.add(id);
  return next;
}

export interface BulkEdit {
  /** Moves the items to this day. */
  date?: string;
  /** Food only: the meal they were. */
  mealSlot?: MealSlot;
  /** Scales food and activity amounts, such as 0.5 for half. */
  scale?: number;
}

const times = (value: number | null | undefined, by: number, places = 1) =>
  value == null ? value : Math.round(value * by * 10 ** places) / 10 ** places;

/** An item's entry with a bulk edit applied. Measurements keep their values: they aren't amounts. */
export function edited(entry: EntryInput, edit: BulkEdit): EntryInput {
  const out: EntryInput = { ...entry };
  if (edit.date) out.occurredOn = edit.date;
  if (entry.kind === 'FOOD' && entry.food) {
    const food = { ...entry.food };
    if (edit.mealSlot) food.mealSlot = edit.mealSlot;
    if (edit.scale != null && edit.scale !== 1) {
      const by = edit.scale;
      food.kcal = times(food.kcal, by, 0);
      food.proteinG = times(food.proteinG, by);
      food.carbsG = times(food.carbsG, by);
      food.fatG = times(food.fatG, by);
      food.fibreG = times(food.fibreG, by);
      food.sugarG = times(food.sugarG, by);
      food.alcoholStd = times(food.alcoholStd, by);
      food.quantity = food.quantity == null ? food.quantity : times(food.quantity, by, 2);
    }
    out.food = food;
  }
  if (entry.kind === 'ACTIVITY' && entry.activity && edit.scale != null && edit.scale !== 1) {
    out.activity = { ...entry.activity, activeKcal: times(entry.activity.activeKcal, edit.scale, 0) };
  }
  return out;
}

/** The changes a bulk edit makes: one update per item it changes that isn't saved yet. */
export function bulkChanges(items: DraftItem[], edit: BulkEdit): DraftItemChange[] {
  return items
    .filter((item) => item.status !== 'COMMITTED' && item.entry)
    .map((item) => ({ item, entry: edited(item.entry!, edit) }))
    .filter(({ item, entry }) => JSON.stringify(entry) !== JSON.stringify(item.entry))
    .map(({ item, entry }) => ({ op: 'UPDATE', id: item.id, entry }));
}

/** The field an item's amount lives in, as on the phone: food kcal, activity kcal or the value. */
export function amountOf(entry: EntryInput): number | null | undefined {
  if (entry.kind === 'FOOD') return entry.food?.kcal;
  if (entry.kind === 'ACTIVITY') return entry.activity?.activeKcal;
  return entry.measurement?.value;
}

export function withAmount(entry: EntryInput, description: string, amount: number | null): EntryInput {
  const out: EntryInput = { ...entry, description: description.trim() || entry.description };
  if (amount == null) return out;
  if (entry.kind === 'FOOD') out.food = { ...entry.food, kcal: amount };
  else if (entry.kind === 'ACTIVITY') out.activity = { ...entry.activity, activeKcal: amount };
  else out.measurement = { ...entry.measurement, value: amount };
  return out;
}

const sameYear = new Intl.DateTimeFormat('en-AU', { weekday: 'short', day: 'numeric', month: 'short' });
const otherYear = new Intl.DateTimeFormat('en-AU', {
  weekday: 'short',
  day: 'numeric',
  month: 'short',
  year: 'numeric',
});

/** "Mon 3 Mar", with the year when it isn't this one: imported days are often from years back. */
export function draftDay(iso: string | undefined, now: Date = new Date()): string {
  if (!iso) return '';
  const day = new Date(`${iso.slice(0, 10)}T00:00:00`);
  if (Number.isNaN(day.getTime())) return iso;
  return (day.getFullYear() === now.getFullYear() ? sameYear : otherYear).format(day).replace(',', '');
}

// --- One import: its columns, how its days come in, and its run (FR-BACK-06). ---

export type ImportView = Schemas['ImportView'];
export type ImportMapping = Schemas['ImportMapping'];
export type ImportMode = NonNullable<ImportView['mode']>;
export type MeasurementType = Schemas['MeasurementTypeView'];

export const importKey = (id: string) => ['imports', id] as const;

/** An import, checked every few seconds while Claude itemises it in the background. */
export function useImport(id: string) {
  return useQuery({
    queryKey: importKey(id),
    queryFn: async () => data(await api.GET('/api/v1/imports/{id}', { params: { path: { id } } })),
    refetchInterval: (query) => {
      const status = query.state.data?.status;
      return status === 'QUEUED' || status === 'RUNNING' ? 3000 : false;
    },
  });
}

export function useMeasurementTypes() {
  return useQuery({
    queryKey: ['measurement-types'],
    queryFn: async () =>
      (data(await api.GET('/api/v1/measurement-types')).types ?? []).filter((t) => t.archivedAt == null),
  });
}

/** Sends a file to be read: the server parses it and keeps only its rows. */
export async function uploadImport(file: File, progress: string): Promise<ImportView> {
  const form = new FormData();
  form.append('file', file, file.name);
  return data(
    await api.POST('/api/v1/imports', {
      params: { query: { progress } },
      body: form as unknown as { file: string },
      bodySerializer: (body) => body as unknown as FormData,
    }),
  );
}

/** Whether a mapping can make daily totals, and whether it has notes for Claude to itemise. */
export function modesFor(mapping: ImportMapping): { totals: boolean; itemised: boolean } {
  return {
    totals:
      mapping.kcal != null ||
      (mapping.measurements ?? []).length > 0 ||
      (mapping.activities ?? []).length > 0,
    itemised: mapping.notes != null,
  };
}

/** The mode to send with a mapping: the one chosen while it still applies, else one that does. */
export function modeFor(current: ImportMode | null | undefined, mapping: ImportMapping): ImportMode {
  const { totals, itemised } = modesFor(mapping);
  if (current === 'ITEMISED' && itemised) return 'ITEMISED';
  if (current === 'DAILY_TOTALS' && totals) return 'DAILY_TOTALS';
  return totals || !itemised ? 'DAILY_TOTALS' : 'ITEMISED';
}

/** What itemising would cost, in words; null without an estimate. */
export function costText(estimate: ImportView['estimate']): string | null {
  if (!estimate || !estimate.days || estimate.costAud == null) return null;
  return estimate.costAud < 0.01
    ? 'under 1c'
    : new Intl.NumberFormat('en-AU', { style: 'currency', currency: 'AUD' }).format(estimate.costAud);
}

export const STAGE: Record<string, string> = {
  READING_FILE: 'Reading the file',
  FINDING_DAYS: 'Finding the days',
  SAVING_IMPORT: 'Keeping its rows',
  READING_ROWS: 'Reading the rows',
  CHECKING_LOGGED: 'Checking what’s already logged',
  BUILDING_DRAFT: 'Building the draft',
  FITTING_ENTRIES: 'Fitting the entries',
  SAVING_DRAFT: 'Saving the draft',
  SAVING_ENTRIES: 'Saving entries',
  FINISHING: 'Finishing',
};

export const PROVENANCE_CHOICES: { value: NonNullable<ImportMapping['provenance']>; label: string }[] = [
  { value: 'PRECISE', label: 'Precise: weighed or from labels' },
  { value: 'ESTIMATED', label: 'Estimated at the time' },
  { value: 'RECONSTRUCTED', label: 'Filled in later from memory' },
];

/** How far a request has got, followed by the token sent with it, while it runs. */
export function useRequestProgress(token: string | null) {
  return useQuery({
    queryKey: ['progress', token],
    enabled: token != null,
    refetchInterval: 500,
    retry: false,
    gcTime: 0,
    queryFn: async () =>
      data(await api.GET('/api/v1/progress/{token}', { params: { path: { token: token! } } })),
  });
}

/** A request's progress in words: its stage, and how many of how many when it counts. */
export function progressText(progress: RequestProgress | undefined, waiting: string): string {
  if (!progress?.stage) return waiting;
  const stage = STAGE[progress.stage] ?? waiting;
  return progress.total ? `${stage}, ${progress.done ?? 0} of ${progress.total}` : `${stage}…`;
}
