// Adding, changing and deleting a day's data from Trends, through the same endpoints as the phone:
// every change is a changeset with Undo (FR-HIST-01, FR-HIST-02), and a device's steps or active
// burn is corrected with an override, never edited (FR-HIST-04).

import { useMutation, useQuery, useQueryClient, type QueryClient } from '@tanstack/react-query';
import { api, changedElsewhere, data } from '../../api/client';
import type { Entry } from '../../api/types';
import type { components } from '../../api/schema';

export type OverrideView = components['schemas']['OverrideView'];
export type OverrideMetric = 'STEPS' | 'ACTIVE_KCAL';

/** The measurement type a metric charts, such as `weight` for `measurement.weight`. */
export function measurementKey(metric: string): string | null {
  const match = /^measurement\.([^.]+)$/.exec(metric);
  return match ? match[1]! : null;
}

/** The device figure a metric is, when it can be corrected with an override. */
export function overrideMetric(metric: string): OverrideMetric | null {
  if (metric === 'activity.steps') return 'STEPS';
  if (metric === 'activity.activeKcal') return 'ACTIVE_KCAL';
  return null;
}

/** Whether a metric is a day's food and drink, made of entries that can be deleted. */
export function isFoodMetric(metric: string): boolean {
  return metric.startsWith('intake.') || metric === 'meals.count' || metric === 'alcohol.stdDrinks';
}

const entriesKey = (iso: string) => ['trends-day', 'entries', iso] as const;
const overridesKey = (iso: string) => ['trends-day', 'overrides', iso] as const;
const effectiveKey = (iso: string) => ['trends-day', 'effective', iso] as const;

/** Everything logged on a day, deleted entries left out. */
export function useDayEntries(iso: string) {
  return useQuery({
    queryKey: entriesKey(iso),
    queryFn: async () =>
      data(await api.GET('/api/v1/entries', { params: { query: { from: iso, to: iso } } })).entries ?? [],
    select: (entries: Entry[]) => entries.filter((e) => !e.deleted),
  });
}

export function useDayOverrides(iso: string, enabled: boolean) {
  return useQuery({
    queryKey: overridesKey(iso),
    queryFn: async () =>
      data(await api.GET('/api/v1/overrides', { params: { query: { from: iso, to: iso } } })).overrides ?? [],
    enabled,
  });
}

export function useEffective(iso: string, enabled: boolean) {
  return useQuery({
    queryKey: effectiveKey(iso),
    queryFn: async () =>
      data(await api.GET('/api/v1/effective', { params: { query: { from: iso, to: iso } } }))[0] ?? null,
    enabled,
  });
}

/** After a change: the day's lists, every chart and the day views that show it. */
function refresh(client: QueryClient) {
  void client.invalidateQueries({ queryKey: ['trends-day'] });
  void client.invalidateQueries({ queryKey: ['trend'] });
  void client.invalidateQueries({ queryKey: ['explain'] });
  void client.invalidateQueries({ queryKey: ['day'] });
  void client.invalidateQueries({ queryKey: ['history'] });
}

const key = () => ({ header: { 'Idempotency-Key': crypto.randomUUID() } });

export interface ReadingInput {
  value: number;
  value2?: number | null;
  /** The unit it was typed in, when not the type's own, such as lb for a weight (FR-MEAS-02). */
  unit?: string | null;
  /** HH:mm, or null for no time. */
  time: string | null;
  note?: string | null;
}

/** Logs a reading of a measurement type on a day. Resolves to the changeset, for Undo. */
export function useAddReading(iso: string, typeKey: string) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (input: ReadingInput) =>
      data(
        await api.POST('/api/v1/entries', {
          params: key(),
          body: {
            description: 'Added in Trends',
            entries: [
              {
                kind: 'MEASUREMENT',
                occurredOn: iso,
                time: input.time,
                measurement: {
                  typeKey,
                  value: input.value,
                  value2: input.value2 ?? null,
                  ...(input.unit ? { unit: input.unit } : {}),
                  note: input.note ?? null,
                },
              },
            ],
          },
        }),
      ).changesetId!,
    onSuccess: () => refresh(client),
  });
}

/** Changes a reading's value, time or note. Resolves to the changeset, for Undo. */
export function useChangeReading() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async ({ entry, input }: { entry: Versioned; input: ReadingInput }) =>
      data(
        await api.PATCH('/api/v1/entries/{id}', {
          params: { path: { id: entry.id! }, ...key() },
          body: {
            // Changed on another device since this copy: refused (FR-SYNC-05).
            expectedVersion: entry.version ?? undefined,
            time: input.time ?? undefined,
            clearTime: input.time == null ? true : undefined,
            measurement: {
              value: input.value,
              value2: input.value2 ?? null,
              unit: input.unit ?? undefined,
              note: input.note ?? '',
            },
          },
        }),
      ).changesetId!,
    onSuccess: () => refresh(client),
    onError: (error) => refreshIfChangedElsewhere(client, error),
  });
}

/** An entry as last read: its id, and the version a change to it is made from (FR-SYNC-05). */
type Versioned = Pick<Entry, 'id' | 'version'>;

/** Deletes an entry, unless it changed on another device since its version (FR-SYNC-05). */
export function useDeleteEntry() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (entry: Versioned) =>
      data(
        await api.DELETE('/api/v1/entries/{id}', {
          params: {
            path: { id: entry.id! },
            query: { expectedVersion: entry.version ?? undefined },
            ...key(),
          },
        }),
      ).changesetId!,
    onSuccess: () => refresh(client),
    onError: (error) => refreshIfChangedElsewhere(client, error),
  });
}

/** Reads the day again when a change was refused for one made elsewhere, so what's saved shows. */
function refreshIfChangedElsewhere(client: QueryClient, error: unknown) {
  if (changedElsewhere(error)) refresh(client);
}

/** Puts a change back as it was: the toast's Undo (FR-HIST-02). */
export function useUndo() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (changesetId: string) =>
      data(
        await api.POST('/api/v1/changesets/{id}/undo', {
          params: { path: { id: changesetId } },
          body: { conflictMode: 'ASK' },
        }),
      ),
    onSuccess: () => refresh(client),
  });
}

/** Replaces a device's figure for a day, with a reason (FR-HIST-04). */
export function useCorrect(iso: string, metric: OverrideMetric) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async ({ value, reason }: { value: number; reason: string }) =>
      data(
        await api.POST('/api/v1/overrides', {
          params: key(),
          body: { date: iso, metric, mode: 'REPLACE', value, reason },
        }),
      ).changesetId!,
    onSuccess: () => refresh(client),
  });
}

/** Leaves a synced reading out of every figure, with a reason; a re-sync keeps it out (FR-HIST-04). */
export function useLeaveOut(iso: string) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async ({ entryId, reason }: { entryId: string; reason: string }) =>
      data(
        await api.POST('/api/v1/overrides', {
          params: key(),
          body: { date: iso, metric: 'MEASUREMENT', mode: 'EXCLUDE', targetEntryId: entryId, reason },
        }),
      ).changesetId!,
    onSuccess: () => refresh(client),
  });
}

/** Whether a reading came from a device or a connected source, so a sync owns it. */
export function isSynced(entry: Entry): boolean {
  return entry.source === 'HEALTH_CONNECT' || entry.source === 'SOURCE';
}

/** Removes a correction or an exclusion, bringing the device's figure back. */
export function useRemoveCorrection() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (override: OverrideView) =>
      data(await api.DELETE('/api/v1/overrides/{id}', { params: { path: { id: override.id! } } }))
        .changesetId!,
    onSuccess: () => refresh(client),
  });
}

/** A typed number, or null when the field doesn't hold one. */
export function parseNumber(text: string): number | null {
  const clean = text.trim().replace(',', '.');
  if (!/^-?\d+(\.\d+)?$/.test(clean)) return null;
  return Number(clean);
}
