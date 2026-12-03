import { UsersRound } from 'lucide-react';
import { useQuery } from '@tanstack/react-query';
import { api, data } from '../api/client';
import styles from './SimulatedAiBanner.module.css';

/**
 * Says so on every screen in a demo account (FR-ACC-12): its person is made up, and everyone who
 * opens it shares it, so nothing personal should go in.
 */
export function DemoBanner() {
  const me = useQuery({
    queryKey: ['me'],
    queryFn: async () => data(await api.GET('/api/v1/me')),
    staleTime: 5 * 60_000,
  });
  if (!me.data?.demo) return null;
  return (
    <p className={styles.banner} role="note">
      <UsersRound aria-hidden />
      Demo account. A made-up person, shared by everyone who opens it, so keep anything real out of it.
    </p>
  );
}
