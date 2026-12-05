import { useMutation, useQueries, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';
import { normalsIn, trendIn, useBodyUnit } from '../settings/bodyUnits';

export type TrendResponse = components['schemas']['TrendResponse'];
export type Explanation = components['schemas']['Explanation'];

async function fetchTrend(metric: string, window: string): Promise<TrendResponse> {
  return data(await api.GET('/api/v1/trends', { params: { query: { metric, window } } }));
}

/** Each metric's daily values and trend over a window. */
export function useTrends(metrics: string[], window: string | null, staleTime?: number) {
  const body = useBodyUnit();
  return useQueries({
    queries: metrics.map((metric) => ({
      queryKey: ['trend', metric, window],
      queryFn: () => fetchTrend(metric, window!),
      // Weights in the body-weight unit (FR-MEAS-02).
      select: (trend: TrendResponse) => trendIn(trend, body),
      enabled: window != null,
      ...(staleTime != null && { staleTime }),
      placeholderData: (previous: TrendResponse | undefined) => previous,
    })),
  });
}

export function useHistory(metric: string | undefined) {
  const body = useBodyUnit();
  return useQuery({
    queryKey: ['trend', metric, 'all'],
    queryFn: () => fetchTrend(metric!, 'all'),
    select: (trend) => trendIn(trend, body),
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

export type WorkingSuggestions = components['schemas']['WorkingSuggestions'];
export type WorkingSuggestion = components['schemas']['WorkingSuggestion'];
export type FigurePreview = components['schemas']['FigurePreview'];

/** A setting change to preview: what the setting is called, and its value now and with the change. */
export interface SettingChange {
  key: string;
  name: string;
  value: unknown;
  current: unknown;
  fromCoach: boolean;
}

/**
 * The coach's suggestions for a figure's settings (FR-TRD-10), asked for only once the card is
 * opened. They're kept on the server until the figure's data or settings change.
 */
export function useWorkingSuggestions(figure: string, date: string | undefined, enabled: boolean) {
  return useQuery({
    queryKey: ['working-suggestions', figure, date],
    queryFn: async () =>
      data(await api.GET('/api/v1/stats/working/suggestions', { params: { query: { figure, date } } })),
    enabled,
    retry: false,
  });
}

export function useDismissSuggestion(figure: string) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (s: WorkingSuggestion) => {
      const result = await api.POST('/api/v1/stats/working/suggestions/dismiss', {
        body: { figure, key: s.key ?? '', value: s.value },
      });
      if (!result.response.ok) throw new Error(`The server answered ${result.response.status}`);
    },
    onSettled: () => client.invalidateQueries({ queryKey: ['working-suggestions', figure] }),
  });
}

/** The figure with a setting changed, today and over past days (FR-ENG-02). Nothing is saved. */
export function useFigurePreview(
  figure: string,
  date: string | undefined,
  change: SettingChange,
  window: string,
) {
  return useQuery({
    queryKey: ['figure-preview', figure, date, change.key, JSON.stringify(change.value), window],
    queryFn: async () =>
      data(
        await api.POST('/api/v1/calc-profiles/preview', {
          body: { changes: { [change.key]: change.value }, figure, date, window },
        }),
      ).figure,
    retry: false,
    placeholderData: (previous) => previous,
  });
}

/** Saves a setting change. It applies to every past day (SPEC D44), so every figure is reloaded. */
export function useApplyChange() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (change: SettingChange) =>
      data(await api.POST('/api/v1/calc-profiles', { body: { changes: { [change.key]: change.value } } })),
    onSuccess: () => client.invalidateQueries(),
  });
}

export type MetricNormal = components['schemas']['MetricNormal'];

/** Your normal for each metric on a day (FR-TRD-13); metrics without one are left out. */
export function useNormals(metrics: string[], date: string, enabled: boolean) {
  const body = useBodyUnit();
  return useQuery({
    queryKey: ['normals', date, metrics.join(',')],
    queryFn: async () =>
      data(
        await api.GET('/api/v1/stats/normal', {
          params: { query: { date, metrics } },
          querySerializer: { array: { style: 'form', explode: false } },
        }),
      ),
    select: (normals) => normalsIn(normals, body),
    enabled: enabled && metrics.length > 0,
  });
}
