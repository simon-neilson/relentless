// Goals on the web (D51, FR-WEB-14): a goal's page and past goals.
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';
import { addDays, isoDate, parseIsoDate } from '../../lib/dates';
import { goalPageIn, pastGoalsIn, useBodyUnit } from '../settings/bodyUnits';
import type { Point } from '../trends/series';

type Schemas = components['schemas'];
export type GoalPage = Schemas['GoalPage'];
export type MovingFigure = Schemas['MovingFigure'];
export type PastGoal = Schemas['PastGoal'];
export type GoalChartWeeks = Schemas['GoalChartWeeks'];

export const goalKeys = {
  page: (id: string, date: string) => ['goal', id, date] as const,
  past: ['goals', 'past'] as const,
  weeks: (id: string, date: string, window: string) => ['goal', id, date, 'weeks', window] as const,
};

/** A goal on a day, and what's moving with it (FR-GOAL-16, FR-GOAL-17). */
export function useGoalPage(id: string, date: string) {
  const body = useBodyUnit();
  return useQuery({
    queryKey: goalKeys.page(id, date),
    queryFn: async () =>
      data(await api.GET('/api/v1/goals/{id}/page', { params: { path: { id }, query: { date } } })),
    // A goal in kg shows in the body-weight unit (FR-MEAS-02).
    select: (page) => goalPageIn(page, body),
  });
}

/**
 * A weekly goal's figure for each week of a window, for its chart (FR-GOAL-16), worked out by the
 * server by the goal's own rule. Off while `id` or `window` is null.
 */
export function useGoalWeeks(id: string | null, date: string, window: string | null) {
  return useQuery({
    queryKey: goalKeys.weeks(id ?? '', date, window ?? ''),
    queryFn: async () =>
      data(
        await api.GET('/api/v1/goals/{id}/weeks', {
          params: { path: { id: id! }, query: { date, window: window! } },
        }),
      ),
    enabled: id != null && window != null,
    placeholderData: (previous: GoalChartWeeks | undefined) => previous,
  });
}

/** A weekly goal's weeks as chart points, shifted by `shiftDays` for the year before. */
export function weekPoints(weeks: GoalChartWeeks | undefined, shiftDays = 0): Point[] {
  const out: Point[] = [];
  for (const week of weeks?.weeks ?? []) {
    const date = parseIsoDate(week.start);
    if (!date) continue;
    out.push({
      date: new Date(date.getFullYear(), date.getMonth(), date.getDate() + shiftDays),
      iso: week.start!,
      value: week.value ?? null,
      trend: null,
      soFar: week.underWay,
    });
  }
  return out;
}

/** The days a run of weeks covers, from the first's start to the last's end; undefined with none. */
export function weeksSpan(weeks: Point[]): { from: string; to: string } | undefined {
  const first = weeks[0];
  const last = weeks.at(-1);
  if (!first || !last) return undefined;
  return { from: first.iso, to: isoDate(addDays(last.date, 6)) };
}

/** Every retired goal, most recently retired first (FR-GOAL-22). */
export function usePastGoals(enabled = true) {
  const body = useBodyUnit();
  return useQuery({
    queryKey: goalKeys.past,
    queryFn: async () => data(await api.GET('/api/v1/goals/past')),
    select: (past) => pastGoalsIn(past, body),
    enabled,
  });
}

/** Pauses, resumes or makes active again a goal (FR-GOAL-22). */
export function useGoalLifecycle() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async ({
      id,
      action,
      shift,
    }: {
      id: string;
      action: 'PAUSE' | 'RESUME' | 'REACTIVATE';
      shift?: boolean;
    }) =>
      data(
        await api.POST('/api/v1/goals/{id}/lifecycle', {
          params: { path: { id } },
          body: { action, shift: action === 'RESUME' ? (shift ?? false) : null },
        }),
      ),
    onSuccess: () =>
      void client.invalidateQueries({
        predicate: (q) => q.queryKey[0] === 'goal' || q.queryKey[0] === 'goals' || q.queryKey[0] === 'day',
      }),
  });
}

/** A figure's verdict in words, neutral when it's usual (FR-GOAL-17). */
export const VERDICT: Record<string, string> = {
  HELPING: 'Helping',
  WATCH: 'Watch',
  USUAL: 'Usual',
};

/** The same days a year earlier, to draw faintly behind a goal's line (FR-GOAL-16). */
export function yearEarlier(from: string, to: string): string {
  // A leap day falls back to the 28th, the nearest day the year before has.
  const back = (iso: string) => `${Number(iso.slice(0, 4)) - 1}${iso.slice(4).replace('-02-29', '-02-28')}`;
  return `range:${back(from)}..${back(to)}`;
}

/**
 * The metric to format a goal's figures as: a trend reads like the measurement it smooths, to one
 * decimal place, so 84.2 kg doesn't show as 84.
 */
export function figureMetric(metric: string | null | undefined): string {
  if (!metric) return '';
  return metric.endsWith('.trend') && !metric.startsWith('measurement.') ? `measurement.${metric}` : metric;
}
