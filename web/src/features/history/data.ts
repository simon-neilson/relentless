import { useQuery } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';

type Schemas = components['schemas'];
export type ChangesetView = Schemas['ChangesetView'];
export type EntityChange = Schemas['EntityChange'];

/** The list: each change with its count, not what it changed, which is most of the read. */
export function useHistory(from: string, to: string) {
  return useQuery({
    queryKey: ['history', from, to],
    queryFn: async () =>
      data(await api.GET('/api/v1/history', { params: { query: { from, to, changes: false } } })),
  });
}

/** One change with everything it changed, once it's opened. */
export function useChangeset(id: string | undefined) {
  return useQuery({
    queryKey: ['history', 'changeset', id],
    enabled: id != null,
    queryFn: async () => data(await api.GET('/api/v1/changesets/{id}', { params: { path: { id: id! } } })),
  });
}

/** Where a change came from, as the phone says it. */
export const ORIGIN: Record<string, string> = {
  CHAT: 'From chat',
  FORM: 'By hand',
  PHOTO: 'From a photo',
  IMPORT: 'From an import',
  BACKFILL: 'From a back-fill',
  ESTIMATE: 'Backfilled estimate',
  SYNC: 'From your watch',
  COACH: 'From the coach',
  WORKOUT: 'From a workout',
  UNDO: 'An undo',
  REVERT: 'A put-back',
};

export const ACTION: Record<string, string> = {
  CREATED: 'Added',
  CHANGED: 'Changed',
  DELETED: 'Deleted',
  RESTORED: 'Restored',
};

/** Changes grouped by the day they were made, newest first. */
export function byDay(changesets: ChangesetView[]): { day: string; changesets: ChangesetView[] }[] {
  const groups = new Map<string, ChangesetView[]>();
  const sorted = [...changesets].sort((a, b) => (b.createdAt ?? '').localeCompare(a.createdAt ?? ''));
  for (const changeset of sorted) {
    const at = changeset.createdAt ? new Date(changeset.createdAt) : null;
    const day = at && !Number.isNaN(at.getTime()) ? localDay(at) : '';
    groups.set(day, [...(groups.get(day) ?? []), changeset]);
  }
  return [...groups.entries()].map(([day, list]) => ({ day, changesets: list }));
}

function localDay(at: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${at.getFullYear()}-${pad(at.getMonth() + 1)}-${pad(at.getDate())}`;
}
