import { FlaskConical } from 'lucide-react';
import { useQuery } from '@tanstack/react-query';
import { api, data } from '../api/client';
import styles from './SimulatedAiBanner.module.css';

/**
 * Says so on every screen when Claude is simulated, as it is everywhere but production, so no one
 * takes a canned answer for the coach's (TEST-STRATEGY §4.2).
 */
export function SimulatedAiBanner() {
  const status = useQuery({
    queryKey: ['ai-status'],
    queryFn: async () => data(await api.GET('/api/v1/ai/status')),
    staleTime: Infinity,
  });
  if (!status.data?.simulated) return null;
  return (
    <p className={styles.banner} role="note">
      <FlaskConical aria-hidden />
      Simulated AI. The coach&apos;s answers here are canned, and Claude isn&apos;t called.
    </p>
  );
}
