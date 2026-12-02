import { useQueries, useQuery } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';

export type TrendResponse = components['schemas']['TrendResponse'];
export type Explanation = components['schemas']['Explanation'];

async function fetchTrend(metric: string, window: string): Promise<TrendResponse> {
  return data(await api.GET('/api/v1/trends', { params: { query: { metric, window } } }));
}

/** Each metric's daily values and trend over a window. */
export function useTrends(metrics: string[], window: string | null) {
  return useQueries({
    queries: metrics.map((metric) => ({
      queryKey: ['trend', metric, window],
      queryFn: () => fetchTrend(metric, window!),
      enabled: window != null,
      placeholderData: (previous: TrendResponse | undefined) => previous,
    })),
  });
}

export function useHistory(metric: string | undefined) {
  return useQuery({
    queryKey: ['trend', metric, 'all'],
    queryFn: () => fetchTrend(metric!, 'all'),
    enabled: !!metric,
    staleTime: 5 * 60_000,
  });
}

export function useMeasurementTypes() {
  return useQuery({
    queryKey: ['measurement-types'],
    queryFn: async () => data(await api.GET('/api/v1/measurement-types')),
    staleTime: 10 * 60_000,
  });
}

export function useExplanation(figure: string | null, date: string) {
  return useQuery({
    queryKey: ['explain', figure, date],
    queryFn: async () =>
      data(await api.GET('/api/v1/stats/explain', { params: { query: { figure: figure!, date } } })),
    enabled: !!figure,
  });
}
