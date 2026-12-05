import { useQuery } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';
import { addDays, isoDate, today } from '../../lib/dates';

type Schemas = components['schemas'];
export type Overview = Schemas['AdminOverviewResponse'];
export type Person = Schemas['AdminPerson'];
export type Engagement = Schemas['AdminEngagementResponse'];
export type RetentionRow = Schemas['AdminRetentionRow'];
export type AiUsage = Schemas['AdminAiUsageResponse'];
export type AiGroup = Schemas['AdminAiGroup'];
export type AiFigures = Schemas['AdminAiFigures'];
export type OwnAiProvider = Schemas['AdminOwnAiProvider'];
export type ProblemsResponse = Schemas['AdminProblemsResponse'];
export type Problem = Schemas['AdminProblem'];
export type Note = Schemas['AdminNote'];
export type FirstRun = Schemas['AdminFirstRunResponse'];
export type FirstRunRow = Schemas['AdminFirstRunRow'];

/** The console's preset periods (FR-ADM-10). */
export type PeriodKey = 'week' | '4weeks' | 'month' | 'lastmonth';
export type Dimension = 'function' | 'agent' | 'model' | 'person' | 'day';

export interface Period {
  from: string;
  to: string;
}

/** A preset as dates, in the browser's own calendar; the week starts on Monday. */
export function periodOf(key: PeriodKey, now: Date = new Date()): Period {
  const day = today(now);
  switch (key) {
    case 'week':
      return { from: isoDate(addDays(day, -((day.getDay() + 6) % 7))), to: isoDate(day) };
    case 'month':
      return { from: isoDate(new Date(day.getFullYear(), day.getMonth(), 1)), to: isoDate(day) };
    case 'lastmonth':
      return {
        from: isoDate(new Date(day.getFullYear(), day.getMonth() - 1, 1)),
        to: isoDate(new Date(day.getFullYear(), day.getMonth(), 0)),
      };
    default:
      return { from: isoDate(addDays(day, -27)), to: isoDate(day) };
  }
}

export const adminKeys = {
  access: ['me', 'access'] as const,
  all: ['admin'] as const,
};

/** Whether to show the console's link. The server checks the role on every admin request anyway. */
export function useAccess() {
  return useQuery({
    queryKey: adminKeys.access,
    queryFn: async () => data(await api.GET('/api/v1/me/access')),
    staleTime: 5 * 60_000,
  });
}

export function useOverview(period: Period) {
  return useQuery({
    queryKey: [...adminKeys.all, 'overview', period],
    queryFn: async () => data(await api.GET('/api/v1/admin/overview', { params: { query: period } })),
  });
}

export function usePeople() {
  return useQuery({
    queryKey: [...adminKeys.all, 'people'],
    queryFn: async () => data(await api.GET('/api/v1/admin/people')),
  });
}

export function useEngagement(period: Period) {
  return useQuery({
    queryKey: [...adminKeys.all, 'engagement', period],
    queryFn: async () => data(await api.GET('/api/v1/admin/engagement', { params: { query: period } })),
  });
}

export function useRetention() {
  return useQuery({
    queryKey: [...adminKeys.all, 'retention'],
    queryFn: async () => data(await api.GET('/api/v1/admin/retention')),
  });
}

/** Problems and Something's off notes in the period (FR-ADM-15, FR-ADM-16). */
export function useProblems(period: Period) {
  return useQuery({
    queryKey: [...adminKeys.all, 'problems', period],
    queryFn: async () => data(await api.GET('/api/v1/admin/problems', { params: { query: period } })),
  });
}

/** The first-run funnel for people who joined in the last 90 days (FR-ADM-17). */
export function useFirstRun() {
  return useQuery({
    queryKey: [...adminKeys.all, 'first-run'],
    queryFn: async () => data(await api.GET('/api/v1/admin/first-run')),
  });
}

/** 4 min, 2 h 5 min, 3 d: a time since joining. */
export function minutesText(minutes: number | null | undefined): string {
  if (minutes == null) return '–';
  if (minutes < 60) return `${Math.max(0, Math.round(minutes))} min`;
  if (minutes < 24 * 60) {
    const h = Math.floor(minutes / 60);
    const m = Math.round(minutes % 60);
    return m ? `${h} h ${m} min` : `${h} h`;
  }
  return `${Math.round(minutes / (24 * 60))} d`;
}

export function useAiUsage(period: Period, by: Dimension, then: Dimension | null) {
  return useQuery({
    queryKey: [...adminKeys.all, 'ai', period, by, then],
    queryFn: async () =>
      data(
        await api.GET('/api/v1/admin/ai', {
          params: { query: { ...period, by, ...(then ? { then } : {}) } },
        }),
      ),
  });
}

const money = new Intl.NumberFormat('en-AU', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const fine = new Intl.NumberFormat('en-AU', { minimumFractionDigits: 3, maximumFractionDigits: 3 });
const compact = new Intl.NumberFormat('en-AU', { notation: 'compact', maximumFractionDigits: 1 });

/** A$1.50, or A$0.027 for amounts under ten cents (or always, when exact, so a column lines up). */
export function aud(value: number | null | undefined, exact = false): string {
  if (value == null) return '–';
  return `A$${exact || (value !== 0 && Math.abs(value) < 0.1) ? fine.format(value) : money.format(value)}`;
}

/** 5.4M, 666K. */
export function tokens(value: number | null | undefined): string {
  return value == null ? '–' : compact.format(value);
}

/** 3.1% of a whole, or – when there's nothing to share. */
export function share(part: number | undefined, whole: number | undefined): string {
  if (!whole) return '–';
  return `${(((part ?? 0) / whole) * 100).toFixed(1)}%`;
}

/** 7.8 s, or 400 ms. */
export function latency(ms: number | null | undefined): string {
  if (ms == null) return '–';
  return ms < 1000 ? `${Math.round(ms)} ms` : `${(ms / 1000).toFixed(1)} s`;
}

/** A table as text, for TableActions: quoted where a cell needs it. */
export function tableText(rows: (string | number)[][], separator: '\t' | ','): string {
  return rows
    .map((row) =>
      row
        .map((cell) => {
          const text = String(cell);
          return separator === ',' && /[",\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text;
        })
        .join(separator),
    )
    .join('\n');
}
