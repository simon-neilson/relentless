import { useEffect, useRef, useState } from 'react';
import { Calculator, Pencil, Watch } from 'lucide-react';
import { Button } from '../../ui/Button';
import { lateLine, sourceLine, useIgnoreMetric, type MetricStateView } from './states';
import styles from './MetricFlag.module.css';

/**
 * The (!) beside a figure that's late or looks wrong (FR-MET-04, FR-MET-06), and its popover: what's
 * wrong, where the figure comes from, and Ignore until it's back. The fix itself is on the phone,
 * which reads the hub, so the words say what to do there.
 */
export function MetricFlag({
  view,
  hub,
  wrongFigure,
}: {
  view: MetricStateView;
  hub: string;
  /** The figure, when it's outside what the metric can be. */
  wrongFigure?: string;
}) {
  const [open, setOpen] = useState(false);
  const box = useRef<HTMLSpanElement>(null);
  const ignore = useIgnoreMetric();
  useEffect(() => {
    if (!open) return;
    const close = (event: MouseEvent | KeyboardEvent) => {
      if (
        event instanceof KeyboardEvent ? event.key === 'Escape' : !box.current?.contains(event.target as Node)
      )
        setOpen(false);
    };
    document.addEventListener('mousedown', close);
    document.addEventListener('keydown', close);
    return () => {
      document.removeEventListener('mousedown', close);
      document.removeEventListener('keydown', close);
    };
  }, [open]);
  const name = view.label ?? view.metric ?? '';
  const wrong = wrongFigure != null;
  return (
    <span className={styles.wrap} ref={box}>
      <button
        type="button"
        className={styles.flag}
        aria-label={wrong ? `${name} looks wrong. Why?` : `${name} is late. Why?`}
        aria-expanded={open}
        onClick={() => setOpen((o) => !o)}
      >
        !
      </button>
      {open && (
        <span
          className={styles.popover}
          role="dialog"
          aria-label={wrong ? `${name} looks wrong` : `${name} is late`}
        >
          <h3>{wrong ? `${name} looks wrong` : `${name} is late`}</h3>
          <p>
            {wrong
              ? `${wrongFigure} is outside what ${name} can be, so it may be a mistake from a device or app.`
              : lateLine(view, hub)}
          </p>
          <p className="caption muted">{sourceLine(view, hub)}</p>
          {!wrong && (
            <>
              <p className="caption muted">
                Until it’s back, its last figure shows with this mark, and goals and the coach treat it as
                late rather than missed.
                {view.hiddenOn &&
                  ` If nothing comes by ${new Date(`${view.hiddenOn}T00:00:00`).toLocaleDateString('en-AU', { day: 'numeric', month: 'short' })}, it’s hidden until it’s back.`}
              </p>
              <span>
                <Button
                  variant="ghost"
                  disabled={ignore.isPending}
                  onClick={() => ignore.mutate(view.metric!, { onSuccess: () => setOpen(false) })}
                >
                  Ignore until it’s back
                </Button>
              </span>
            </>
          )}
          {/* INTEGRATION(metrics): Leave it out (FR-MET-06) needs an override that keeps one reading or
              day out of goals, the coach and averages. */}
        </span>
      )}
    </span>
  );
}

/** Where a metric's figures come from, with an icon for a device, your logging or a calculation. */
export function SourceLine({
  view,
  hub,
  labels,
}: {
  view: MetricStateView;
  hub: string;
  labels?: Record<string, string>;
}) {
  const Icon = (view.from ?? []).length > 0 ? Calculator : (view.types ?? []).length > 0 ? Watch : Pencil;
  return (
    <span className={`${styles.source} caption muted`}>
      <Icon aria-hidden />
      {sourceLine(view, hub, labels)}
    </span>
  );
}
