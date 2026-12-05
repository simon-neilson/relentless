import { CircleCheck, CircleDashed, CircleMinus } from 'lucide-react';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { StatusChip } from '../../ui/StatusChip';
import { MetricFlag } from './MetricFlag';
import {
  hubName,
  keyCount,
  lateLine,
  noSourceLine,
  sourceLine,
  useKeyMetrics,
  useNotTracked,
  useStopIgnoringMetric,
  type MetricStateView,
} from './states';
import styles from '../settings/Settings.module.css';

/**
 * What's coming in (FR-MET-05, FR-ACC-10): each key metric with a tick, or what's missing and what
 * to do on the phone, and I don't track this. Allowing a type is done on the phone, which reads the
 * hub.
 */
export function WhatsComingInCard() {
  const key = useKeyMetrics();
  const list = key.data?.states ?? [];
  if (list.length === 0) return null;
  const hub = hubName(key.data);
  const count = keyCount(key.data);
  return (
    <GlassCard className={styles.card} aria-labelledby="coming-in-title">
      <header className={styles.cardHead}>
        <div className={styles.grow}>
          <h2 id="coming-in-title" className={styles.cardTitle}>
            What’s coming in
          </h2>
          <p className="muted">
            Your key metrics, and what each needs. If one isn’t coming in, the app that records it, such as
            your watch’s own app, may need to share it with {hub} too.
          </p>
        </div>
        <StatusChip tone={count.arrived >= count.total ? 'good' : 'warn'}>
          {count.arrived} of {count.total}
        </StatusChip>
      </header>
      <ul className={styles.rows}>
        {list.map((view) => (
          <KeyMetricRow key={view.metric} view={view} hub={hub} />
        ))}
      </ul>
    </GlassCard>
  );
}

function KeyMetricRow({ view, hub }: { view: MetricStateView; hub: string }) {
  const notTracked = useNotTracked();
  const stopIgnoring = useStopIgnoringMetric();
  const off = view.notTracked ?? false;
  const coming = view.state === 'COMING_IN';
  const late = view.state === 'LATE';
  const Icon = off ? CircleMinus : coming ? CircleCheck : CircleDashed;
  const line = off
    ? 'You don’t track this'
    : coming
      ? sourceLine(view, hub)
      : late
        ? lateLine(view, hub)
        : noSourceLine(view, hub);
  const name = view.label ?? view.metric ?? '';
  return (
    <li className={styles.row}>
      {late && !off ? (
        <MetricFlag view={view} hub={hub} />
      ) : (
        <Icon
          aria-hidden
          className={styles.deviceIcon}
          style={{ color: coming && !off ? 'var(--color-accent-light)' : 'var(--color-text-muted)' }}
        />
      )}
      <div className={styles.rowText}>
        <span className={styles.rowLabel}>{name}</span>
        <span className="caption muted">{line}</span>
      </div>
      {view.cause === 'IGNORED' && !off && (
        <Button
          variant="ghost"
          disabled={stopIgnoring.isPending}
          onClick={() => stopIgnoring.mutate(view.metric!)}
        >
          Stop ignoring
        </Button>
      )}
      {(!coming || off) && (
        <Button
          variant="ghost"
          disabled={notTracked.isPending}
          aria-label={off ? `Track ${name}` : `I don’t track ${name}`}
          onClick={() => notTracked.mutate({ metric: view.metric!, notTracked: !off })}
        >
          {off ? 'Track it' : 'I don’t track this'}
        </Button>
      )}
    </li>
  );
}
