import { useEffect, useId, useRef, useState } from 'react';
import { X } from 'lucide-react';
import type { components } from '../../api/schema';
import { change as signed, nearest, whole } from '../../lib/format';
import { Button } from '../../ui/Button';
import { IconButton } from '../../ui/IconButton';
import { Segmented } from '../../ui/Segmented';
import { useApplyChange, useFigurePreview, type FigurePreview, type SettingChange } from './data';
import { DayTicks } from './WorkingPicture';
import styles from './Working.module.css';

type PreviewMove = components['schemas']['PreviewMove'];
type Range = 'last:28' | 'last:90' | 'last:365' | 'all';

const PERCENT_KEYS = new Set([
  'bmr.smoothingBeta',
  'bmr.minCoverage',
  'bmr.weightEstimated',
  'bmr.weightReconstructed',
  'trend.weightAlpha',
]);

/** Settings held in kcal say so: a bare 40 beside "changes in a typical week" is a number of nothing. */
const KCAL_KEYS = new Set(['bmr.kcalPerKg', 'bmr.startKcal', 'bmr.driftPerWeek', 'backfill.maxDailyBalance']);

/** A setting's value in plain words: days, a percentage, kcal, on or off. */
export function settingValueText(key: string, value: unknown): string {
  if (value == null) return 'Not set';
  if (typeof value === 'boolean') return value ? 'On' : 'Off';
  if (typeof value === 'number') {
    if (key.endsWith('Days')) return Math.round(value) === 1 ? '1 day' : `${Math.round(value)} days`;
    if (PERCENT_KEYS.has(key)) return `${Math.round(value * 100)}%`;
    // Settings held as a percentage already, such as how far a weigh-in swings.
    if (key.endsWith('Pct')) return `${Number.isInteger(value) ? whole(value) : String(value)}%`;
    const text = Number.isInteger(value) ? whole(value) : String(value);
    return KCAL_KEYS.has(key) ? `${text} kcal` : text;
  }
  return String(value);
}

const MOVES: Record<string, string> = {
  average: 'Average',
  swing: 'Day-to-day swing',
  flagged: 'Days that can’t be trusted',
  balance: 'Average daily balance',
  onBudget: 'Days on budget',
};

function moveValue(m: PreviewMove, v: number | null | undefined): string {
  if (v == null) return '–';
  if (m.unit === 'days') return Math.round(v) === 1 ? '1 day' : `${Math.round(v)} days`;
  if (m.key === 'balance') return `${signed(v, 0)} kcal`;
  return `${whole(v)} ${m.unit ?? ''}`.trim();
}

/**
 * The settings preview (FR-ENG-02), as the phone's: the figure today now and with the change, the
 * past days recalculated, what moves, and Apply. A change applies to every past day (SPEC D44).
 */
export function WorkingPreview({
  figure,
  date,
  change,
  onClose,
}: {
  figure: string;
  date?: string;
  change: SettingChange;
  onClose: (applied: boolean) => void;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  const [range, setRange] = useState<Range>('last:28');
  const preview = useFigurePreview(figure, date, change, range);
  const apply = useApplyChange();
  useEffect(() => {
    const dialog = ref.current;
    if (dialog && !dialog.open) dialog.showModal?.();
    return () => dialog?.close?.();
  }, []);
  return (
    <dialog
      ref={ref}
      className={styles.previewDialog}
      aria-labelledby={`${id}-title`}
      onCancel={(event) => {
        event.preventDefault();
        onClose(false);
      }}
    >
      <header className={styles.previewHead}>
        <div>
          <p className="label">Preview</p>
          <h2 id={`${id}-title`} className={styles.previewTitle}>
            {change.name}
          </h2>
          <p className="muted">
            {settingValueText(change.key, change.current)} → {settingValueText(change.key, change.value)}
            {change.fromCoach && ' · suggested by your coach'}
          </p>
        </div>
        <IconButton label="Close" onClick={() => onClose(false)}>
          <X aria-hidden />
        </IconButton>
      </header>
      {preview.isError ? (
        <p className="muted">The preview couldn’t be worked out. Try again.</p>
      ) : !preview.data ? (
        <p className="muted">Working it out…</p>
      ) : (
        <PreviewBody preview={preview.data} range={range} onRange={setRange} />
      )}
      <footer className={styles.previewActions}>
        {apply.isError && <p className={styles.warning}>The change couldn’t be saved. Try again.</p>}
        <p className="muted caption">
          You can switch back to an earlier set in Calculations. Coach reports already written keep their
          figures.
        </p>
        <div className={styles.previewButtons}>
          <Button variant="ghost" onClick={() => onClose(false)}>
            Cancel
          </Button>
          <Button
            variant="primary"
            disabled={!preview.data || apply.isPending}
            onClick={() => apply.mutate(change, { onSuccess: () => onClose(true) })}
          >
            {apply.isPending ? 'Applying…' : 'Apply'}
          </Button>
        </div>
      </footer>
    </dialog>
  );
}

function PreviewBody({
  preview,
  range,
  onRange,
}: {
  preview: FigurePreview;
  range: Range;
  onRange: (r: Range) => void;
}) {
  const unit = preview.unit === 'kcal' ? 'kcal a day' : (preview.unit ?? '');
  // From the two figures as they're shown, so the three numbers add up.
  const left =
    preview.figure === 'bmr.estimate' && preview.now != null && preview.proposed != null
      ? nearest(preview.proposed) - nearest(preview.now)
      : null;
  // Resting burn's one equation, redone with the change.
  const equation = preview.workingProposed?.bmr?.equation;
  return (
    <div className={styles.picture}>
      <section className={styles.section}>
        <p className="label">Today</p>
        <div className={styles.previewTiles}>
          <div className={styles.tile}>
            <span className="muted caption">Now</span>
            <strong>{whole(preview.now)}</strong>
            <span className="muted caption">{unit}</span>
          </div>
          <div className={`${styles.tile} ${styles.tileStrong}`}>
            <span className="muted caption">With the change</span>
            <strong>{whole(preview.proposed)}</strong>
            <span className="muted caption">{unit}</span>
          </div>
        </div>
        {equation?.resting != null && (
          <p className="muted caption">
            {equation.heading}: eaten {whole(equation.eaten)} − ({equation.restingLabel ?? 'resting'}{' '}
            {whole(equation.resting)} + active {whole(equation.active)}) = weight change{' '}
            {signed(equation.weightChange, 0)}, kcal a day
          </p>
        )}
        {left != null && Math.abs(left) >= 1 && (
          <p>
            Calories left today: {whole(Math.abs(left))} kcal {left > 0 ? 'more' : 'less'}
          </p>
        )}
      </section>
      <section className={styles.section}>
        <p className="label">Past days, recalculated</p>
        <p className="muted caption">
          A change applies to every day back to your first, so past days are worked out again too.
        </p>
        <Segmented<Range>
          label="Past days"
          size="small"
          segments={[
            { value: 'last:28', label: '4 weeks' },
            { value: 'last:90', label: '3 months' },
            { value: 'last:365', label: '1 year' },
            { value: 'all', label: 'All' },
          ]}
          value={range}
          onChange={onRange}
        />
        <PastDays days={preview.days ?? []} />
      </section>
      {(preview.moves?.length ?? 0) > 0 && (
        <section className={styles.section}>
          <p className="label">What moves</p>
          <table className={styles.termList}>
            <thead>
              <tr>
                <th scope="col" />
                <th scope="col" className={styles.num}>
                  Now
                </th>
                <th scope="col" className={styles.num}>
                  With the change
                </th>
              </tr>
            </thead>
            <tbody>
              {preview
                .moves!.filter((m) => m.key && MOVES[m.key])
                .map((m) => (
                  <tr key={m.key}>
                    <th scope="row">{MOVES[m.key!]}</th>
                    <td className={styles.num}>{moveValue(m, m.now)}</td>
                    <td className={styles.num}>{moveValue(m, m.proposed)}</td>
                  </tr>
                ))}
            </tbody>
          </table>
        </section>
      )}
    </div>
  );
}

const WIDTH = 500;
const HEIGHT = 190;

/** Each past day now and with the change: two lines on one scale. */
function PastDays({ days }: { days: FigurePreview['days'] & object }) {
  const values = days.flatMap((d) => [d.now, d.proposed]).filter((v): v is number => v != null);
  if (values.length < 2) return <p className="muted">Not enough past days to draw.</p>;
  const lo = Math.min(...values);
  const hi = Math.max(...values);
  const pad = hi - lo < 1e-6 ? 1 : (hi - lo) * 0.1;
  const right = WIDTH - 50;
  const top = 6;
  const bottom = HEIGHT - 18;
  const x = (i: number) => (days.length < 2 ? right / 2 : (i / (days.length - 1)) * right);
  const y = (v: number) => bottom - ((v - lo + pad) / (hi - lo + 2 * pad)) * (bottom - top);
  const path = (pick: (d: (typeof days)[number]) => number | null | undefined) =>
    days
      .map((d, i) => {
        const v = pick(d);
        return v == null ? null : `${x(i).toFixed(1)},${y(v).toFixed(1)}`;
      })
      .filter((p): p is string => p != null)
      .map((p, i) => `${i === 0 ? 'M' : 'L'}${p}`)
      .join(' ');
  return (
    <figure className={styles.chart}>
      <svg
        viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
        role="img"
        aria-label="The figure on each past day, now and with the change"
      >
        <line x1={0} x2={right} y1={bottom} y2={bottom} className={styles.grid} />
        <path d={path((d) => d.now)} className={styles.bmrLine} />
        <path d={path((d) => d.proposed)} className={styles.proposedLine} />
        <text x={right + 6} y={y(hi) + 4} className={styles.tick}>
          {whole(hi)}
        </text>
        <text x={right + 6} y={y(lo) + 4} className={styles.tick}>
          {whole(lo)}
        </text>
        <DayTicks from={days[0]?.date} to={days[days.length - 1]?.date} right={right} y={HEIGHT - 2} />
      </svg>
      <figcaption className={`muted caption ${styles.key}`}>
        <span className={styles.keyNow}>Now</span>
        <span className={styles.keyWith}>With the change</span>
      </figcaption>
    </figure>
  );
}
