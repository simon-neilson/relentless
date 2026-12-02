import { useEffect, useRef, useState } from 'react';
import { Plus } from 'lucide-react';
import { Button } from '../../ui/Button';
import { GROUPS, MAX_METRICS, type Metric } from './catalog';
import styles from './Trends.module.css';

/** Add metric: every metric, grouped, in a popover. Up to four on at once. */
export function MetricPicker({
  all,
  chosen,
  onAdd,
}: {
  all: Metric[];
  chosen: string[];
  onAdd: (metric: string) => void;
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
            const metrics = all.filter((m) => m.group === group && !chosen.includes(m.metric));
            if (metrics.length === 0) return null;
            return (
              <section key={group}>
                <p className="label">{group}</p>
                <ul>
                  {metrics.map((m) => (
                    <li key={m.metric}>
                      <button
                        type="button"
                        onClick={() => {
                          onAdd(m.metric);
                          setOpen(false);
                        }}
                      >
                        {m.label}
                      </button>
                    </li>
                  ))}
                </ul>
              </section>
            );
          })}
        </div>
      )}
    </div>
  );
}
