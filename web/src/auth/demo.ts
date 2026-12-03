import { useQuery } from '@tanstack/react-query';
import { api, data } from '../api/client';

/**
 * Whether the signed-in account is a shared demo account (FR-ACC-12). A demo hides what it can't
 * do: linking a sign-in, your own AI, imports, adding photos and signing other devices out.
 */
export function useIsDemo(): boolean {
  const me = useQuery({
    queryKey: ['me'],
    queryFn: async () => data(await api.GET('/api/v1/me')),
    staleTime: 5 * 60_000,
  });
  return me.data?.demo === true;
}
