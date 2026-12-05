import { useEffect, useRef, useState } from 'react';
import { Plus } from 'lucide-react';
import { Button } from '../../ui/Button';
import { isShown, type MetricStateView } from '../metrics/states';
import { GROUPS, MAX_METRICS, type Metric } from './catalog';
import styles from './Trends.module.css';

/**
 * Add metric: every metric with a source, grouped, in a popover, and those without one under Past
 * data, whose history stays (FR-MET-03). Up to four on at once.
 */
export function MetricPicker({
  all,
  chosen,
  onAdd,
  states,
}: {
  all: Metric[];
  chosen: string[];
  onAdd: (metric: string) => void;
  states?: Record<string, MetricStateView>;
}) {
  const [open, setOpen] = useState(false);
  const box = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!open) return;
    const close = (event: MouseEvent | KeyboardEvent) => {
      if (
        event instanceof KeyboardEvent ? event.key === 'Escape' : !box.current?.contains(event.target as Node)
      ) {
        if (event instanceof KeyboardEvent) event.preventDefault();
        setOpen(false);
      }
    };
    document.addEventListener('mousedown', close);
    document.addEventListener('keydown', close, true);
    return () => {
      document.removeEventListener('mousedown', close);
      document.removeEventListener('keydown', close, true);
    };
  }, [open]);
  const full = chosen.length >= MAX_METRICS;
  const offered = all.filter((m) => !chosen.includes(m.metric));
  const past = offered.filter((m) => !isShown(states?.[m.metric]));
  const pick = (metric: string) => {
    onAdd(metric);
    setOpen(false);
  };
  return (
    <div className={styles.picker} ref={box}>
      <Button
        icon={<Plus aria-hidden />}
        onClick={() => setOpen((o) => !o)}
        disabled={full}
        aria-expanded={open}
        title={full ? 'Four metrics at most: take one off first' : undefined}
      >
        Add metric
      </Button>
      {open && (
        <div className={styles.menu} role="dialog" aria-label="Add a metric">
          {GROUPS.map((group) => {
            const metrics = offered.filter((m) => m.group === group && isShown(states?.[m.metric]));
            if (metrics.length === 0) return null;
            return (
              <section key={group}>
                <p className="label">{group}</p>
                <ul>
                  {metrics.map((m) => (
                    <li key={m.metric}>
                      <button type="button" onClick={() => pick(m.metric)}>
                        {m.label}
                      </button>
                    </li>
                  ))}
                </ul>
              </section>
            );
          })}
          {past.length > 0 && (
            <section>
              <p className="label">Past data</p>
              <p className="caption muted">Not coming in now. Their history stays.</p>
              <ul>
                {past.map((m) => (
                  <li key={m.metric}>
                    <button type="button" className="muted" onClick={() => pick(m.metric)}>
                      {m.label}
                    </button>
                  </li>
                ))}
              </ul>
            </section>
          )}
        </div>
      )}
    </div>
  );
}
