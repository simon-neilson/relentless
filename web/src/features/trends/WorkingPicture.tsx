import type { components } from '../../api/schema';
import { parseIsoDate } from '../../lib/dates';
import { inUnit, oneDp, whole } from '../../lib/format';
import type { Explanation } from './data';
import styles from './Working.module.css';

type FigurePicture = components['schemas']['FigurePicture'];
type Term = components['schemas']['Term'];
type HistoryDay = components['schemas']['HistoryDay'];

/** The colour a term is drawn in, by what it is (the phone's termColor). */
export function termColour(role: string | null | undefined): string {
  switch (role) {
    case 'eaten':
    case 'meal':
      return 'var(--color-entry-in)';
    case 'resting':
      return 'var(--color-chart-bmr)';
    case 'active':
    case 'steps':
    case 'workouts':
    case 'other':
      return 'var(--color-entry-out)';
    case 'weight':
      return 'var(--color-chart-weight)';
    case 'count':
      return 'var(--color-text-muted)';
    default:
      return 'var(--color-accent-light)';
  }
}

export function termText(term: Term): string {
  if (term.unit === 'kcal' || term.unit == null) return whole(term.value);
  return inUnit(term.value, term.unit);
}

const isBalance = (figure: string | undefined) =>
  figure === 'energy.balance' || figure === 'energy.balanceSmoothed';

/**
 * A figure's working as pictures (FR-TRD-06), for every figure but resting burn: its sum, how its
 * parts compare, and its last four weeks with the days logged and the days it can't be trusted.
 */
export function WorkingPicture({
  explanation,
  picture,
}: {
  explanation: Explanation;
  picture: FigurePicture;
}) {
  const history = picture.history ?? [];
  return (
    <div className={styles.picture}>
      <Sum picture={picture} figure={explanation.figure} />
      {history.filter((d) => d.value != null).length > 1 && (
        <PictureHistory picture={picture} figure={explanation.figure} unit={explanation.unit ?? null} />
      )}
    </div>
  );
}

function Sum({ picture, figure }: { picture: FigurePicture; figure: string | undefined }) {
  const terms = picture.terms ?? [];
  const result = picture.result;
  const untrusted = picture.untrusted ?? null;
  return (
    <section className={styles.section} aria-label="The sum">
      <p className="label">The sum</p>
      {terms.length <= 3 && result ? (
        <Equation
          terms={terms.map((t) => ({ value: termText(t), label: t.label ?? '', colour: termColour(t.role) }))}
          operators={terms.slice(1).map((t) => t.op ?? '+')}
          result={{
            value: termText(result),
            label: result.label ?? '',
            colour: untrusted ? 'var(--color-status-warning)' : termColour(result.role),
          }}
          warning={untrusted != null}
        />
      ) : (
        <TermList terms={terms} result={result} warning={untrusted != null} />
      )}
      <SplitBar rows={barRows(terms, figure)} />
      {untrusted && <p className={`caption ${styles.warning}`}>{untrusted}</p>}
    </section>
  );
}

export interface EquationTile {
  value: string;
  label: string;
  colour: string;
}

/** An equation as tiles, such as eaten − resting burn − active burn = deficit. */
export function Equation({
  terms,
  operators,
  result,
  warning = false,
}: {
  terms: EquationTile[];
  operators: string[];
  result: EquationTile;
  warning?: boolean;
}) {
  return (
    <div className={styles.equation}>
      {terms.map((t, i) => (
        <span key={i} className={styles.equationPart}>
          {i > 0 && <span className={styles.operator}>{operators[i - 1] ?? '+'}</span>}
          <Tile tile={t} />
        </span>
      ))}
      <span className={styles.equationPart}>
        <span className={styles.operator}>=</span>
        <Tile tile={result} strong warning={warning} />
      </span>
    </div>
  );
}

function Tile({
  tile,
  strong = false,
  warning = false,
}: {
  tile: EquationTile;
  strong?: boolean;
  warning?: boolean;
}) {
  const classes = [styles.tile, strong ? styles.tileStrong : '', warning ? styles.tileWarning : '']
    .filter(Boolean)
    .join(' ');
  return (
    <span className={classes}>
      <strong style={{ color: tile.colour }}>{tile.value}</strong>
      <span className="muted caption">{tile.label}</span>
    </span>
  );
}

/** More terms than fit as tiles, such as a day's meals: one row each, then what they come to. */
function TermList({ terms, result, warning }: { terms: Term[]; result: Term | undefined; warning: boolean }) {
  return (
    <table className={styles.termList}>
      <tbody>
        {terms.map((t, i) => (
          <tr key={i}>
            <td className={styles.sign}>{i === 0 ? '' : (t.op ?? '+')}</td>
            <th scope="row">
              <span className={styles.dot} style={{ background: termColour(t.role) }} />
              {t.label}
            </th>
            <td className={styles.num} style={{ color: termColour(t.role) }}>
              {`${termText(t)} ${t.unit ?? ''}`.trim()}
            </td>
          </tr>
        ))}
        {result && (
          <tr className={styles.total}>
            <td className={styles.sign}>=</td>
            <th scope="row">{result.label}</th>
            <td
              className={styles.num}
              style={{ color: warning ? 'var(--color-status-warning)' : termColour(result.role) }}
            >
              {`${termText(result)} ${result.unit ?? ''}`.trim()}
            </td>
          </tr>
        )}
      </tbody>
    </table>
  );
}

type Segment = { value: number; colour: string; label: string };

/**
 * How the parts compare: what was eaten against what was burnt for a balance, and each part's share
 * of the whole where they add up. Null where a bar wouldn't mean anything.
 */
export function barRows(terms: Term[], figure: string | undefined): Segment[][] | null {
  const values = terms.map((t) => t.value ?? 0);
  if (terms.length < 2 || values.some((v) => v < 0)) return null;
  const segment = (t: Term, i: number): Segment => ({
    value: values[i]!,
    colour: termColour(t.role),
    label: t.label ?? '',
  });
  if (figure === 'energy.balance') {
    return [[segment(terms[0]!, 0)], terms.slice(1).map((t, i) => segment(t, i + 1))];
  }
  if (terms.every((t) => t.op == null || t.op === '+')) return [terms.map(segment)];
  return null;
}

/** Bars of coloured segments on one scale, so their lengths compare. */
export function SplitBar({ rows }: { rows: Segment[][] | null }) {
  if (!rows) return null;
  const total = Math.max(...rows.map((r) => r.reduce((sum, s) => sum + s.value, 0)));
  if (total <= 0) return null;
  return (
    <div className={styles.splitBar} aria-hidden="true">
      {rows.map((row, r) => (
        <div key={r} className={styles.splitRow}>
          {row
            .filter((s) => s.value > 0)
            .map((s, i) => (
              <span
                key={i}
                title={`${s.label} ${whole(s.value)}`}
                style={{ width: `${(100 * s.value) / total}%`, background: s.colour, opacity: 1 - 0.15 * i }}
              />
            ))}
        </div>
      ))}
    </div>
  );
}

const WIDTH = 300;
const HEIGHT = 140;
const LABELS = 40;
const DOTS = 12;
const shortDay = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });

/** The first and last day under a chart. */
export function DayTicks({
  from,
  to,
  right,
  y = HEIGHT - 2,
}: {
  from?: string;
  to?: string;
  right: number;
  y?: number;
}) {
  const first = parseIsoDate(from);
  const last = parseIsoDate(to);
  if (!first || !last) return null;
  return (
    <>
      <text x={0} y={y} className={styles.tick}>
        {shortDay.format(first)}
      </text>
      <text x={right} y={y} className={styles.tick} textAnchor="end">
        {shortDay.format(last)}
      </text>
    </>
  );
}

/** The words under the last four weeks: how many days were logged, and how many can't be trusted. */
export function historyCaption(days: HistoryDay[], logged: number, weighed: boolean): string {
  const flagged = days.filter((d) => d.flagged).length;
  const first = weighed
    ? `Weighed in on ${logged} of ${days.length} days.`
    : `${logged} of ${days.length} days logged.`;
  if (flagged === 0) return first;
  return `${first} ${flagged === 1 ? '1 day can’t' : `${flagged} days can’t`} be trusted, in amber.`;
}

/**
 * The last four weeks: bars for an energy figure (above and below zero for a balance), a line for a
 * smoothed measurement. A day not logged has a hollow dot under it and a faint bar, and a day that
 * can't be trusted is amber.
 */
export function PictureHistory({
  picture,
  figure,
  unit,
}: {
  picture: FigurePicture;
  figure: string | undefined;
  unit: string | null;
}) {
  const days = picture.history ?? [];
  const line = unit !== 'kcal';
  const signed = isBalance(figure);
  const caption = historyCaption(days, picture.daysLogged ?? 0, line);
  const values = days.map((d) => d.value).filter((v): v is number => v != null);
  let lo = Math.min(...values);
  let hi = Math.max(...values);
  if (!line) {
    lo = Math.min(lo, 0);
    hi = Math.max(hi, 0);
  }
  if (hi - lo < 1e-6) {
    hi += 1;
    if (line) lo -= 1;
  }
  const pad = line ? (hi - lo) * 0.15 : 0;
  const top = 6;
  const bottom = HEIGHT - DOTS - 14;
  const right = WIDTH - LABELS;
  const y = (v: number) => bottom - ((v - (lo - pad)) / (hi - lo + 2 * pad)) * (bottom - top);
  const step = right / days.length;
  const x = (i: number) => step * (i + 0.5);
  const zero = line ? null : y(0);
  const label = (v: number) => (line ? oneDp(v) : whole(v));
  const path = days
    .map((d, i) => (d.value == null ? null : `${x(i).toFixed(1)},${y(d.value).toFixed(1)}`))
    .filter((p): p is string => p != null)
    .map((p, i) => `${i === 0 ? 'M' : 'L'}${p}`)
    .join(' ');
  const barClass = (v: number, d: HistoryDay) =>
    d.flagged ? styles.barFlagged : signed ? (v <= 0 ? styles.barGood : styles.barIn) : styles.barPlain;

  return (
    <section className={styles.section}>
      <p className="label">Last 4 weeks</p>
      <figure className={styles.chart}>
        <svg viewBox={`0 0 ${WIDTH} ${HEIGHT}`} role="img" aria-label={`Chart: ${caption}`}>
          <line x1={0} x2={right} y1={top} y2={top} className={styles.grid} />
          <line x1={0} x2={right} y1={bottom} y2={bottom} className={styles.grid} />
          {zero != null && <line x1={0} x2={right} y1={zero} y2={zero} className={styles.reference} />}
          {line ? (
            <path d={path} className={styles.weightLine} />
          ) : (
            days.map((d, i) => {
              if (d.value == null) return null;
              const top = Math.min(y(d.value), zero!);
              const height = Math.max(1, Math.abs(y(d.value) - zero!));
              return (
                <rect
                  key={i}
                  x={x(i) - step * 0.32}
                  y={top}
                  width={step * 0.64}
                  height={height}
                  rx={1.5}
                  className={barClass(d.value, d)}
                  opacity={d.logged ? 0.9 : 0.4}
                >
                  <title>{`${d.date}: ${whole(d.value)}`}</title>
                </rect>
              );
            })
          )}
          {days.map((d, i) => (
            <circle
              key={i}
              cx={x(i)}
              cy={HEIGHT - 14 - DOTS / 2}
              r={2.5}
              className={d.logged ? styles.dotLogged : styles.dotMissing}
            />
          ))}
          <text x={right + 6} y={y(hi) + 4} className={styles.tick}>
            {label(hi)}
          </text>
          <text x={right + 6} y={y(lo) + 4} className={styles.tick}>
            {label(lo)}
          </text>
          <DayTicks from={days[0]?.date} to={days[days.length - 1]?.date} right={right} />
        </svg>
        <figcaption className="muted caption">{caption}</figcaption>
      </figure>
    </section>
  );
}
