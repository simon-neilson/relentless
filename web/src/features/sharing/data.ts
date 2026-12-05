import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ApiError, api, data } from '../../api/client';
import type { components } from '../../api/schema';
import { addDays, parseIsoDate, today } from '../../lib/dates';

type Schemas = components['schemas'];

/**
 * An answer as the server sends it: every field present, null where it says so. The generated
 * types mark every field optional.
 */
export type Full<T> = T extends (infer U)[]
  ? Full<U>[]
  : T extends object
    ? { [K in keyof T]-?: Full<T[K]> }
    : T;
export type Sharing = Full<Schemas['SharingResponse']>;
export type ShareEntry = Full<Schemas['SharingEntry']>;
export type SharePreview = Full<Schemas['SharingPreview']>;
export type ShareLook = Full<Schemas['SharingLook']>;
export type ManagerProfile = Full<Schemas['ManagerProfileResponse']>;
export type People = Full<Schemas['PeopleResponse']>;
export type PersonSummary = Full<Schemas['PersonSummary']>;
export type PeopleCode = Full<Schemas['PeopleCode']>;
export type PeopleAsk = Full<Schemas['PeopleAsk']>;
export type PersonOverview = Full<Schemas['PersonOverview']>;
export type PersonGoal = Full<Schemas['PersonGoal']>;
export type PersonSessionItem = Full<Schemas['PersonSessionItem']>;
export type PersonSessions = Full<Schemas['PersonSessions']>;
export type PersonSession = Full<Schemas['PersonSession']>;
export type PersonExercises = Full<Schemas['PersonExercises']>;
export type PersonExercise = Full<Schemas['PersonExercise']>;
export type PersonPlan = Full<Schemas['PersonPlan']>;
export type PersonBody = Full<Schemas['PersonBody']>;
export type PersonTrend = Full<Schemas['PersonTrend']>;
export type PersonSet = Full<Schemas['PersonSet']>;

// Everything here stays in memory only: nothing of another person's is kept in the browser
// (FR-SHR-07, FR-WEB-11).

/** A 404 is an answer here: sharing is off, the account isn't a manager, or the share has ended. */
function orNull<T>(error: unknown): T | null {
  if (error instanceof ApiError && error.status === 404) return null;
  throw error;
}

const sharingKey = ['sharing'] as const;
const managerKey = ['manager'] as const;
const peopleKey = ['people'] as const;

// ---- The person's Sharing (FR-SHR-03, FR-SHR-04) ----------------------------------------------

/** The person's Sharing; null while sharing is switched off. */
export function useSharing() {
  return useQuery({
    queryKey: sharingKey,
    queryFn: async () => {
      try {
        return data(await api.GET('/api/v1/me/shares')) as Sharing;
      } catch (error) {
        return orNull<Sharing>(error);
      }
    },
  });
}

/** What a code asks for. Nothing is shared until the person says so. */
export function usePreviewCode() {
  return useMutation({
    mutationFn: async (code: string) =>
      data(await api.POST('/api/v1/me/shares/preview', { body: { code } })) as SharePreview,
  });
}

function useRefreshSharing() {
  const client = useQueryClient();
  return () => client.invalidateQueries({ queryKey: sharingKey });
}

export function useShare() {
  const refresh = useRefreshSharing();
  return useMutation({
    mutationFn: async (body: { code: string; categoryIds: string[]; body: boolean }) =>
      data(await api.POST('/api/v1/me/shares', { body })),
    onSuccess: refresh,
  });
}

export function useChangeShare() {
  const refresh = useRefreshSharing();
  return useMutation({
    mutationFn: async ({ id, ...body }: { id: string; categoryIds: string[]; body: boolean }) =>
      data(await api.PATCH('/api/v1/me/shares/{id}', { params: { path: { id } }, body })),
    onSuccess: refresh,
  });
}

export function useStopSharing() {
  const refresh = useRefreshSharing();
  return useMutation({
    mutationFn: async (id: string) => {
      const result = await api.DELETE('/api/v1/me/shares/{id}', { params: { path: { id } } });
      if (!result.response.ok) throw new ApiError(result.response.status, result.error);
    },
    onSuccess: refresh,
  });
}

/** A manager's looks over the last 90 days, newest first. */
export function useLooks(id: string | null) {
  return useQuery({
    queryKey: ['sharing', 'looks', id],
    enabled: id != null,
    queryFn: async () =>
      (
        data(await api.GET('/api/v1/me/shares/{id}/views', { params: { path: { id: id ?? '' } } })) as Full<
          Schemas['SharingLooksResponse']
        >
      ).looks,
  });
}

// ---- The manager's side (FR-SHR-01, FR-SHR-02, FR-SHR-06) ----------------------------------------

/** The signed-in manager's profile; null for anyone who isn't one. */
export function useManager() {
  return useQuery({
    queryKey: managerKey,
    staleTime: 5 * 60_000,
    queryFn: async () => {
      try {
        return data(await api.GET('/api/v1/me/manager')) as ManagerProfile;
      } catch (error) {
        return orNull<ManagerProfile>(error);
      }
    },
  });
}

export function useSaveManager() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (body: { displayName: string; title: string }) =>
      data(await api.PATCH('/api/v1/me/manager', { body })) as ManagerProfile,
    onSuccess: (profile) => client.setQueryData(managerKey, profile),
  });
}

export function useAcceptTerms() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (version: number) =>
      data(await api.POST('/api/v1/me/manager/terms', { body: { version } })) as ManagerProfile,
    onSuccess: (profile) => client.setQueryData(managerKey, profile),
  });
}

/** "I'm here for the people I look after", or "Use Relentless for yourself" (FR-SHR-01). */
export function useSetManagerOnly() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (managerOnly: boolean) =>
      data(await api.PUT('/api/v1/me/manager/only', { body: { managerOnly } })) as ManagerProfile,
    onSuccess: (profile) => client.setQueryData(managerKey, profile),
  });
}

/** The manager's own label for someone (FR-SHR-06); blank clears it. Only the manager sees it. */
export function useLabelPerson() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async ({ shareId, label }: { shareId: string; label: string }) => {
      const result = await api.PATCH('/api/v1/people/{shareId}', {
        params: { path: { shareId } },
        body: { label },
      });
      if (!result.response.ok) throw new ApiError(result.response.status, result.error);
    },
    onSuccess: () => client.invalidateQueries({ queryKey: peopleKey }),
  });
}

export function usePeople() {
  return useQuery({
    queryKey: peopleKey,
    queryFn: async () => data(await api.GET('/api/v1/people')) as People,
  });
}

export function useAskOptions() {
  return useQuery({
    queryKey: ['people', 'ask-options'],
    staleTime: 60 * 60_000,
    queryFn: async () =>
      (data(await api.GET('/api/v1/people/code/options')) as Full<Schemas['PeopleAskOptions']>).categories,
  });
}

export function useNewCode() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (body: { categoryKeys: string[]; body: boolean }) =>
      data(await api.POST('/api/v1/people/code', { body })),
    onSuccess: () => client.invalidateQueries({ queryKey: peopleKey }),
  });
}

export function useRemovePerson() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (shareId: string) => {
      const result = await api.DELETE('/api/v1/people/{shareId}', { params: { path: { shareId } } });
      if (!result.response.ok) throw new ApiError(result.response.status, result.error);
    },
    onSuccess: () => client.invalidateQueries({ queryKey: peopleKey }),
  });
}

// ---- A person's page (FR-SHR-06) -----------------------------------------------------------------

const path = (shareId: string) => ({ params: { path: { shareId } } });

export function usePersonOverview(shareId: string) {
  return useQuery({
    queryKey: ['people', shareId, 'overview'],
    queryFn: async () =>
      data(await api.GET('/api/v1/people/{shareId}/overview', path(shareId))) as PersonOverview,
  });
}

export function usePersonSessions(shareId: string, from: string, to: string) {
  return useQuery({
    queryKey: ['people', shareId, 'sessions', from, to],
    queryFn: async () =>
      data(
        await api.GET('/api/v1/people/{shareId}/sessions', {
          params: { path: { shareId }, query: { from, to } },
        }),
      ) as PersonSessions,
  });
}

export function usePersonSession(shareId: string, sessionId: string | null) {
  return useQuery({
    queryKey: ['people', shareId, 'session', sessionId],
    enabled: sessionId != null,
    queryFn: async () =>
      data(
        await api.GET('/api/v1/people/{shareId}/sessions/{sessionId}', {
          params: { path: { shareId, sessionId: sessionId ?? '' } },
        }),
      ) as PersonSession,
  });
}

export function usePersonExercises(shareId: string) {
  return useQuery({
    queryKey: ['people', shareId, 'exercises'],
    queryFn: async () =>
      data(await api.GET('/api/v1/people/{shareId}/exercises', path(shareId))) as PersonExercises,
  });
}

export function usePersonExercise(shareId: string, exerciseId: string | null) {
  return useQuery({
    queryKey: ['people', shareId, 'exercise', exerciseId],
    enabled: exerciseId != null,
    queryFn: async () =>
      data(
        await api.GET('/api/v1/people/{shareId}/exercises/{exerciseId}', {
          params: { path: { shareId, exerciseId: exerciseId ?? '' } },
        }),
      ) as PersonExercise,
  });
}

/** The active block's grid; null when no block of shared sessions is running. */
export function usePersonPlan(shareId: string) {
  return useQuery({
    queryKey: ['people', shareId, 'plan'],
    queryFn: async () => {
      try {
        return data(await api.GET('/api/v1/people/{shareId}/plan', path(shareId))) as PersonPlan;
      } catch (error) {
        return orNull<PersonPlan>(error);
      }
    },
  });
}

export function usePersonBody(shareId: string, days: number, enabled: boolean) {
  return useQuery({
    queryKey: ['people', shareId, 'body', days],
    enabled,
    queryFn: async () =>
      data(
        await api.GET('/api/v1/people/{shareId}/body', {
          params: { path: { shareId }, query: { days } },
        }),
      ) as PersonBody,
  });
}

// ---- Words and order -----------------------------------------------------------------------------

/** The server's reason, when it gave one. */
export function sharingProblem(error: unknown): string {
  if (error instanceof ApiError) {
    const detail = (error.body as { detail?: unknown } | undefined)?.detail;
    if (typeof detail === 'string') return detail;
  }
  return 'That didn’t work. Try again.';
}

/** Whole days from one day to another. */
function daysBetween(from: Date, to: Date): number {
  return Math.round((today(to).getTime() - today(from).getTime()) / 86_400_000);
}

/**
 * The last session in kind words (FR-SHR-06, D56): "Today", "Yesterday", "Last session 9 days ago".
 * Never "missed" or "slipping".
 */
export function lastSessionWords(day: string | null | undefined, now: Date = new Date()): string {
  const date = parseIsoDate(day);
  if (!date) return 'No sessions yet';
  const days = daysBetween(date, now);
  if (days <= 0) return 'Today';
  if (days === 1) return 'Yesterday';
  return `Last session ${days} days ago`;
}

/** "Looked today", "Looked 3 days ago", or "Hasn’t looked yet". */
export function lookedWords(at: string | null | undefined, now: Date = new Date()): string {
  if (!at) return 'Hasn’t looked yet';
  const days = daysBetween(new Date(at), now);
  if (days <= 0) return 'Looked today';
  if (days === 1) return 'Looked yesterday';
  return `Looked ${days} days ago`;
}

/** "3 of 4" against a shared weekly goal, or "3 this week" without one. */
export function weekWords(sessions: number, target: number | null | undefined): string {
  return target ? `${sessions} of ${target}` : `${sessions} this week`;
}

export type PeopleSort = 'recent' | 'longest' | 'name';

/**
 * People in the chosen order (FR-SHR-06): the most recent session first, the longest since a
 * session first, or A to Z. Anyone no longer sharing goes last.
 */
export function sortPeople(people: PersonSummary[], sort: PeopleSort): PersonSummary[] {
  const last = (p: PersonSummary) => p.lastSession?.day ?? '';
  const byName = (a: PersonSummary, b: PersonSummary) => a.name.localeCompare(b.name);
  const order = (a: PersonSummary, b: PersonSummary) => {
    if (sort === 'name') return byName(a, b);
    if (sort === 'longest') return last(a).localeCompare(last(b)) || byName(a, b);
    return last(b).localeCompare(last(a)) || byName(a, b);
  };
  return [...people].sort((a, b) => Number(a.endedAt != null) - Number(b.endedAt != null) || order(a, b));
}

/** The link a code is shared as: it opens Sharing with the code filled in. */
export function codeLink(code: string, origin: string = window.location.origin): string {
  return `${origin}/share/${encodeURIComponent(code)}`;
}

/** The default Sessions range: the last 12 weeks to today. */
export function defaultRange(now: Date = new Date()): { from: Date; to: Date } {
  const to = today(now);
  return { from: addDays(to, -83), to };
}
