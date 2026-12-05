// The Goals layout on the web (D51, FR-WEB-14): the switch, a goal's page and past goals.
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';
import { settingValue, useSettings } from '../settings/data';
import { goalPageIn, pastGoalsIn, useBodyUnit } from '../settings/bodyUnits';

type Schemas = components['schemas'];
export type GoalPage = Schemas['GoalPage'];
export type MovingFigure = Schemas['MovingFigure'];
export type PastGoal = Schemas['PastGoal'];

/** Whether the Goals layout is on (`ui.goalsLayout`, D51). Off until the settings load. */
export function useGoalsLayout(): boolean {
  return settingValue(useSettings().data?.settings, 'ui.goalsLayout', false);
}

export const goalKeys = {
  page: (id: string, date: string) => ['goal', id, date] as const,
  past: ['goals', 'past'] as const,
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
