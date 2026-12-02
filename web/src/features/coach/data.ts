import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, data } from '../../api/client';

export const briefingKey = ['briefing', 'today'] as const;

/** Today's briefing as it stands: ready, being written, failed or not yet asked for. */
export function useTodaysBriefing() {
  return useQuery({
    queryKey: briefingKey,
    queryFn: async () => data(await api.GET('/api/v1/briefings/today')),
  });
}

export function useRefreshBriefing() {
  const client = useQueryClient();
  return () => client.invalidateQueries({ queryKey: briefingKey });
}
