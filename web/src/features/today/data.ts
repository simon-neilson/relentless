import { useQuery } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { TodayLayout } from '../../api/types';

/** The phone's default card order and tiles (TodayLayouts.DEFAULT_ORDER, defaultTodayMetrics). */
export const DEFAULT_CARDS = ['budget', 'coach', 'energy', 'macros', 'metrics', 'session', 'timeline'];
export const DEFAULT_METRICS = [
  'measurement.weight',
  'measurement.waist',
  'activity.steps',
  'sleep.duration',
  'heart.resting',
];

/** The standard cards that show, in your order; ones not saved yet show in their default place. */
export function shownCards(layout: TodayLayout | undefined): string[] {
  const cards = layout?.cards ?? [];
  const named = new Set(cards.map((card) => card.key));
  return [
    ...cards
      .filter((card) => card.key && DEFAULT_CARDS.includes(card.key) && card.shown !== false)
      .map((c) => c.key!),
    ...DEFAULT_CARDS.filter((key) => !named.has(key)),
  ];
}

export function todayMetrics(layout: TodayLayout | undefined): string[] {
  return layout?.metrics ?? DEFAULT_METRICS;
}

export function useTodayLayout() {
  return useQuery({
    queryKey: ['today', 'layout'],
    queryFn: async () => data(await api.GET('/api/v1/today/layout')),
    staleTime: 5 * 60_000,
  });
}

export const dayKeys = {
  stats: (date: string) => ['day', date, 'stats'] as const,
  entries: (date: string) => ['day', date, 'entries'] as const,
  goals: (date: string) => ['day', date, 'goals'] as const,
  tiles: (date: string, metrics: string[]) => ['day', date, 'tiles', metrics.join(',')] as const,
};

export function useDayStats(date: string) {
  return useQuery({
    queryKey: dayKeys.stats(date),
    queryFn: async () => data(await api.GET('/api/v1/stats/days/{date}', { params: { path: { date } } })),
    placeholderData: (previous) => previous,
  });
}

export function useDayEntries(date: string) {
  return useQuery({
    queryKey: dayKeys.entries(date),
    queryFn: async () => data(await api.GET('/api/v1/days/{date}', { params: { path: { date } } })),
  });
}

export function useGoals(date: string) {
  return useQuery({
    queryKey: dayKeys.goals(date),
    queryFn: async () => data(await api.GET('/api/v1/goals', { params: { query: { date } } })),
  });
}

export function useTiles(date: string, metrics: string[]) {
  return useQuery({
    queryKey: dayKeys.tiles(date, metrics),
    queryFn: async () =>
      data(
        await api.GET('/api/v1/stats/days/{date}/tiles', {
          params: { path: { date }, query: { metrics } },
          querySerializer: { array: { style: 'form', explode: false } },
        }),
      ),
    enabled: metrics.length > 0,
  });
}
