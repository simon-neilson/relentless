import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import styles from './Today.module.css';

/**
 * Goals suggested from what you wrote in About you, or changes to goals you have, waiting for a
 * tap (FR-TRD-16, D78): the web's share of To check. Confirming a change updates the goal itself;
 * No thanks means it isn't suggested again. With nothing waiting, the card isn't there.
 */
export function GoalsToConfirmCard({ date }: { date: string }) {
  const client = useQueryClient();
  const checks = useQuery({
    queryKey: ['today', 'checks', date],
    queryFn: async () => data(await api.GET('/api/v1/today/checks', { params: { query: { date } } })),
  });
  const decide = useMutation({
    mutationFn: async ({
      id,
      version,
      status,
    }: {
      id: string;
      version: number;
      status: 'CONFIRMED' | 'REJECTED';
    }) =>
      data(
        await api.PATCH('/api/v1/context/targets/{id}', {
          params: { path: { id } },
          body: { expectedVersion: version, status },
        }),
      ),
    onSettled: () => {
      void client.invalidateQueries({ queryKey: ['today', 'checks'] });
      void client.invalidateQueries({ queryKey: ['day'] });
      void client.invalidateQueries({ queryKey: ['context'] });
    },
  });
  const items = (checks.data?.items ?? []).filter((c) => c.kind === 'GOAL_TO_CONFIRM' && c.target?.id);
  if (!items.length) return null;

  return (
    <GlassCard className={`${styles.card} ${styles.wide}`} aria-labelledby="to-confirm-title">
      <h2 id="to-confirm-title" className="label">
        Goals to confirm
      </h2>
      <ul className={styles.toConfirm}>
        {items.map((item) => {
          const target = item.target!;
          const answer = (status: 'CONFIRMED' | 'REJECTED') =>
            decide.mutate({ id: target.id!, version: target.version ?? 1, status });
          return (
            <li key={item.key}>
              <p>
                {item.replaces
                  ? `Change a goal to ${target.summary}. It was ${item.replaces.summary}.`
                  : `New goal from ${target.sectionTitle}: ${target.summary}`}
              </p>
              <div className={styles.toConfirmActions}>
                <Button variant="primary" disabled={decide.isPending} onClick={() => answer('CONFIRMED')}>
                  Confirm
                </Button>
                <Button disabled={decide.isPending} onClick={() => answer('REJECTED')}>
                  No thanks
                </Button>
              </div>
            </li>
          );
        })}
      </ul>
      {decide.isError && <p className="caption muted">That didn’t save. Try again.</p>}
    </GlassCard>
  );
}
