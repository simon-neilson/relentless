import { useId, type CSSProperties, type ReactNode } from 'react';
import { Clock, Info, TriangleAlert } from 'lucide-react';
import type { components } from '../../api/schema';
import { parseIsoDate } from '../../lib/dates';
import { change, oneDp, weighIn as weighInText, whole } from '../../lib/format';
import { useBodyUnit } from '../settings/bodyUnits';
import { symbol } from '../train/units';
import type { Explanation } from './data';
import { useWidth } from './useWidth';
import styles from './Working.module.css';

type Bmr = components['schemas']['BmrWorking'];
type BmrDay = components['schemas']['BmrDay'];
type DayKind = NonNullable<BmrDay['kind']>;
type ScaleRow = components['schemas']['BmrScaleRow'];

const kcal = (value: number | null | undefined) => whole(value);

/** To the nearest ten, as the sheet's sentences give a range. */
const toTen = (value: number) => whole(Math.round(value / 10) * 10);

/** A date as the sheet's sentences give it: 3 June. */
const dayMonth = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'long', timeZone: 'UTC' });
const weekday = new Intl.DateTimeFormat('en-AU', { weekday: 'short', timeZone: 'UTC' });

/** A date as a whole number of days, so a day is a day whatever the clocks do. */
function dayNumber(iso: string | null | undefined): number | null {
  const date = parseIsoDate(iso);
  return date ? Math.round(Date.UTC(date.getFullYear(), date.getMonth(), date.getDate()) / 86_400_000) : null;
}

const dayOf = (number: number) => dayMonth.format(new Date(number * 86_400_000));

/**
 * Whether what these days say is marked as doubtful: too far from the figure to be taken at its
 * word, or a figure that looks too low or too high.
 */
const doubted = (b: Bmr) => !!b.held || b.flag != null;

/** The smallest of the steps that's at least `raw`: a round gap between a chart's grid lines. */
const niceStep = (raw: number, steps: number[]) => steps.find((s) => s >= raw) ?? steps[steps.length - 1]!;

// ---------------------------------------------------------------------------
// The answer: what it is, how sure it is, why, and what to do

/**
 * Resting burn's answer, under the figure (FR-TRD-06, as on the phone): what it is, how sure it is,
 * why in two lines, the one thing to do, and then anything else to know. The server writes every
 * sentence, the same for the phone and the web; this lays them out.
 */
export function BmrAnswer({ explanation }: { explanation: Explanation }) {
  const b = explanation.bmr!;
  return (
    <div className={styles.answer}>
      {b.about && <p className={styles.about}>{b.about}</p>}
      <BmrConfidenceLine b={b} />
      {(b.why ?? []).map((line) => (
        <p key={line} className={styles.why}>
          {line}
        </p>
      ))}
      {b.next && (
        <div className={styles.next}>
          <p className="label">Next</p>
          <p>{b.next}</p>
        </div>
      )}
      {(b.notes ?? []).map((note) => (
        <WorkingNote key={note}>{note}</WorkingNote>
      ))}
    </div>
  );
}

/**
 * How much the figure can be leaned on, as bars and words, with its give or take; or what's flagged
 * about it. A figure that hasn't been checked since a date says so with a clock in place of the
 * bars, which would read as how sure it is now.
 */
export function BmrConfidenceLine({ b }: { b: Bmr }) {
  if (b.flag) {
    return (
      <p className={styles.flag}>
        <TriangleAlert aria-hidden />
        {b.flag}
      </p>
    );
  }
  if (!b.confidenceLabel) return null;
  const level = b.confidence === 'FIRM' ? 3 : b.confidence === 'EARLY' ? 2 : 1;
  return (
    <p className={styles.confidence}>
      {b.lastChecked != null ? (
        <Clock className={styles.checked} aria-hidden />
      ) : (
        <span className={styles.strength} aria-hidden="true">
          {[1, 2, 3].map((bar) => (
            <span key={bar} className={bar <= level ? styles.strengthOn : undefined} />
          ))}
        </span>
      )}
      <strong>{b.confidenceLabel}</strong>
      {b.plusMinus != null && <span className="muted">give or take {kcal(b.plusMinus)}</span>}
    </p>
  );
}

/** A note on the working: a tile with an info icon. */
export function WorkingNote({ children }: { children: ReactNode }) {
  return (
    <p className={styles.noteTile}>
      <Info aria-hidden />
      <span>{children}</span>
    </p>
  );
}

// ---------------------------------------------------------------------------
// The pictures

/**
 * Resting burn's pictures, under the answer: the one equation with the person's numbers, the days
 * that count, the weigh-ins and the line the weight change is read along, how far the days moved
 * the figure, and the figure over the last weeks. Each is left out when there's nothing to draw.
 */
export function BmrPictures({ explanation }: { explanation: Explanation }) {
  const b = explanation.bmr!;
  const weighIns = weighInsOf(explanation);
  return (
    <div className={styles.picture}>
      {b.equation && <EquationCard b={b} />}
      {b.daysTitle != null && (b.days?.length ?? 0) > 0 && <DaysCard b={b} />}
      {weighIns.worthDrawing && <WeighInsCard b={b} data={weighIns} />}
      {scaleRows(b).length > 0 && <ScaleCard b={b} />}
      {b.historyTitle != null && historyDays(b).length > 1 && <HistoryCard b={b} />}
    </div>
  );
}

// ---------------------------------------------------------------------------
// The one equation

function EquationCard({ b }: { b: Bmr }) {
  const equation = b.equation!;
  return (
    <section className={styles.card}>
      <BmrEquationHeading b={b} />
      {equation.known && <BmrEquationRow b={b} />}
      {equation.caption && <p className="muted caption">{equation.caption}</p>}
      {equation.weightLine && <p className="muted caption">{equation.weightLine}</p>}
    </section>
  );
}

/** What the equation's tiles are of, and their unit: every tile is in kcal a day, said once. */
export function BmrEquationHeading({ b }: { b: Bmr }) {
  const equation = b.equation;
  return (
    <p className={styles.cardHead}>
      <span className="label">{equation?.heading ?? ''}</span>
      {equation?.known && <span className="muted caption">kcal a day</span>}
    </p>
  );
}

interface Term {
  value: string;
  label: string;
  colour: string;
  /** A second line under the label: what the number stands for in another unit. */
  sub?: string;
}

/** A term with nothing to put in it yet. */
const UNKNOWN = 'color-mix(in srgb, var(--color-text-muted) 70%, transparent)';

/**
 * The one equation resting burn is solved from, as tiles: eaten − (resting + active) = weight
 * change, for an average day. Resting and active sit together as what was burned, and resting, the
 * one that isn't measured, is the tile that stands out, named for the days it's worked out over so
 * it isn't taken for the day's resting burn. A term with nothing to put in it yet is a question mark.
 */
export function BmrEquationRow({ b }: { b: Bmr }) {
  const e = b.equation!;
  // The server gives the weights in the body-weight unit (FR-MEAS-02).
  const unit = symbol(useBodyUnit());
  const term = (value: string | null, label: string, colour: string): Term => ({
    value: value ?? '?',
    label,
    colour: value == null ? UNKNOWN : colour,
  });
  const eaten = term(e.eaten == null ? null : kcal(e.eaten), 'eaten', 'var(--color-entry-in)');
  const resting = term(
    e.resting == null ? null : kcal(e.resting),
    e.restingLabel ?? 'resting',
    doubted(b) ? 'var(--color-status-warning)' : 'var(--color-accent-light)',
  );
  const active = term(e.active == null ? null : kcal(e.active), 'active', 'var(--color-entry-out)');
  const weight: Term = {
    ...term(
      e.weightChange == null ? null : change(e.weightChange, 0),
      'weight change',
      'var(--color-chart-weight)',
    ),
    // The tile is in kcal a day like the rest; the kilos it stands for sit under it, so nobody has
    // to wonder what the number is of.
    sub: b.weightChange == null ? undefined : `${change(b.weightChange, 2)} ${unit}`,
  };
  return (
    <div
      className={styles.bmrEquation}
      role="img"
      aria-label={`Eaten ${eaten.value}, less resting ${resting.value} and active ${active.value}, is a weight change of ${weight.value}, in kcal a day`}
    >
      <TermTile term={eaten} />
      <span className={styles.operator}>−</span>
      <div className={styles.burned}>
        {/* The bracket is named and given no total: what these days put resting at isn't the figure
            the app goes by, so their sum would be a number of nothing. */}
        <span className="muted caption">burned</span>
        <div className={styles.burnedTerms}>
          <TermTile term={resting} filled={e.resting != null} />
          <span className={styles.operator}>+</span>
          <TermTile term={active} />
        </div>
      </div>
      <span className={styles.operator}>=</span>
      <TermTile term={weight} />
    </div>
  );
}

function TermTile({ term, filled = false }: { term: Term; filled?: boolean }) {
  const classes = [styles.term];
  if (filled) classes.push(styles.termFilled);
  // A number with a sign and a thousands comma is a size down, so it stays inside its tile.
  if (term.value.length > 5) classes.push(styles.termLong);
  return (
    <span className={classes.join(' ')} style={{ '--term': term.colour } as CSSProperties}>
      <strong>{term.value}</strong>
      <span className="muted caption">{term.label}</span>
      {term.sub && <span className="muted caption">{term.sub}</span>}
    </span>
  );
}

// ---------------------------------------------------------------------------
// Keys

type Mark =
  | 'dot'
  | 'hollowDot'
  | 'ring'
  | 'cross'
  | 'line'
  | 'dashed'
  | 'band'
  | 'square'
  | 'dashedSquare'
  | 'faintSquare'
  | 'dotSquare';

interface KeyItem {
  mark: Mark;
  colour: string;
  label: string;
}

/** A chart's key: each mark with what it stands for. */
function Key({ items }: { items: (KeyItem | false | null | undefined)[] }) {
  const shown = items.filter((item): item is KeyItem => !!item);
  if (shown.length === 0) return null;
  return (
    <ul className={styles.keyRow}>
      {shown.map((item) => (
        <li key={item.label}>
          <MarkIcon mark={item.mark} colour={item.colour} />
          {item.label}
        </li>
      ))}
    </ul>
  );
}

function MarkIcon({ mark, colour }: { mark: Mark; colour: string }) {
  const stroke = { stroke: colour, strokeWidth: 1.6, strokeLinecap: 'round' as const, fill: 'none' };
  let shape: ReactNode;
  switch (mark) {
    case 'dot':
      shape = <circle cx={7} cy={6} r={3.5} fill={colour} />;
      break;
    case 'hollowDot':
      shape = <circle cx={7} cy={6} r={3.5} {...stroke} strokeWidth={1.4} />;
      break;
    case 'ring':
      shape = <circle cx={7} cy={6} r={5} {...stroke} />;
      break;
    case 'cross':
      shape = <path d="M3 2 L11 10 M3 10 L11 2" {...stroke} />;
      break;
    case 'line':
      shape = <path d="M0 6 H14" {...stroke} strokeWidth={2.5} />;
      break;
    case 'dashed':
      shape = <path d="M0 6 H14" {...stroke} strokeWidth={1.5} strokeDasharray="4 3" strokeLinecap="butt" />;
      break;
    case 'band':
      shape = <rect x={0} y={0} width={14} height={12} rx={3} fill={colour} opacity={0.22} />;
      break;
    case 'square':
      shape = <rect x={1.5} y={0.5} width={11} height={11} rx={3} fill={colour} opacity={0.3} />;
      break;
    case 'dashedSquare':
    case 'faintSquare':
      shape = (
        <rect
          x={1.5}
          y={0.5}
          width={11}
          height={11}
          rx={3}
          {...stroke}
          strokeWidth={1.5}
          strokeDasharray="3 3"
          strokeLinecap="butt"
          opacity={mark === 'faintSquare' ? 0.35 : 1}
        />
      );
      break;
    case 'dotSquare':
      shape = <circle cx={7} cy={6} r={1.8} fill={colour} opacity={0.6} />;
      break;
  }
  return (
    <svg className={styles.mark} viewBox="0 0 14 12" aria-hidden="true">
      {shape}
    </svg>
  );
}

// ---------------------------------------------------------------------------
// The days that count

const count = (days: BmrDay[], kind: DayKind) => days.filter((d) => d.kind === kind).length;

/**
 * The days the weight change is read over, one square each: counted, filled in later, not logged,
 * or left out, with the dates they run between. Drawn only when they aren't all the same, with the
 * server's words on what that does.
 */
function DaysCard({ b }: { b: Bmr }) {
  const days = b.days ?? [];
  const logged = count(days, 'LOGGED');
  const later = count(days, 'FILLED_LATER');
  const none = count(days, 'NOT_LOGGED');
  const leftOut = count(days, 'LEFT_OUT');
  const open = count(days, 'OPEN');
  const compact = days.length > 10;
  // With an answer of their own, the filled squares are the days that count in it. With none,
  // they're only the days that are logged.
  const sum = b.equation?.resting != null;
  const from = dayNumber(days[0]?.date);
  const to = dayNumber(days[days.length - 1]?.date);
  return (
    <section className={styles.card}>
      <p className="label">{b.daysTitle}</p>
      <div
        className={compact ? styles.daySquares : `${styles.daySquares} ${styles.daySquaresWide}`}
        aria-hidden="true"
      >
        {days.map((d, i) => {
          const date = dayNumber(d.date);
          // A day left out is a dot, with no letter over it.
          const letter =
            compact || date == null || d.kind === 'LEFT_OUT'
              ? ''
              : weekday.format(new Date(date * 86_400_000)).slice(0, 1);
          return (
            <span key={d.date ?? i} className={styles[`day_${d.kind ?? 'NOT_LOGGED'}`]}>
              {letter}
            </span>
          );
        })}
      </div>
      {from != null && to != null && from !== to && (
        <p className="muted caption">
          {dayOf(from)} to {dayOf(to)}
        </p>
      )}
      {/* The key counts each kind, so no sentence has to. */}
      <Key
        items={[
          logged > 0 && {
            mark: 'square',
            colour: 'var(--color-entry-in)',
            label: sum ? `${logged} counted` : `${logged} logged`,
          },
          later > 0 && {
            mark: 'dashedSquare',
            colour: 'var(--color-text-muted)',
            label:
              (b.fromWeighIns ?? true) ? `${later} filled in later, not counted` : `${later} filled in later`,
          },
          none > 0 && {
            mark: 'faintSquare',
            colour: 'var(--color-text-muted)',
            label: `${none} not logged`,
          },
          leftOut > 0 && {
            mark: 'dotSquare',
            colour: 'var(--color-text-muted)',
            label: `${leftOut} left out`,
          },
          open > 0 && {
            mark: 'faintSquare',
            colour: 'var(--color-text-muted)',
            label: `${open} still open`,
          },
        ]}
      />
      {(b.dayNotes ?? []).map((note) => (
        <p key={note} className="muted caption">
          {note}
        </p>
      ))}
    </section>
  );
}

// ---------------------------------------------------------------------------
// The weigh-ins, and the line the weight change is read along

interface Point {
  day: number;
  kg: number;
}

function point(date: string | null | undefined, kg: number | null | undefined): Point | null {
  const day = dayNumber(date);
  return day == null || kg == null ? null : { day, kg };
}

const points = (weighIns: components['schemas']['BmrWeighIn'][] | undefined): Point[] =>
  (weighIns ?? []).flatMap((w) => point(w.date, w.kg) ?? []);

/** What the weigh-ins chart draws. */
function weighInsOf(e: Explanation) {
  const b = e.bmr!;
  const fromWeighIns = b.fromWeighIns ?? true;
  /** The line the change is read along: one straight stretch for each run of weigh-ins. */
  const lines: (readonly [Point, Point])[] = [];
  for (const s of b.segments ?? []) {
    const from = point(s.from, s.start);
    const to = point(s.to, s.end);
    if (from && to) lines.push([from, to]);
  }
  // Or, for a method that reads the weight trend, the one change read from it.
  if (lines.length === 0 && !fromWeighIns) {
    const from = point(b.periodFrom, b.weightStart);
    const to = point(b.periodTo, b.weightEnd);
    if (from && to) lines.push([from, to]);
  }
  /** The weigh-ins the change is read from: the ones on the line. */
  const used = points(b.weighIns);
  /** Weigh-ins that are right as far as anyone can tell, and not on the line. */
  const notUsed = points(b.weighInsApart);
  /** Weigh-ins left out as wrong. */
  const leftOut = points(b.weighInsLeftOut);
  /** Whether the weight trend sits away from the weigh-ins, which the sheet then points out. */
  const trendOff = !!b.trendOff;
  return {
    used,
    notUsed,
    leftOut,
    /**
     * The weight trend, day by day, drawn only where the sheet says it's behind the weigh-ins.
     * Anywhere else it would be a line with no words to go with it.
     */
    trend: trendOff ? (e.inputs ?? []).flatMap((d) => point(d.date, d.trend) ?? []) : [],
    /** One of the weigh-ins used that sits well off the line through the others. */
    toCheck: point(b.weighInToCheck?.date, b.weighInToCheck?.kg),
    lines,
    fromWeighIns,
    /** A single weigh-in is a dot with nothing to compare it with, so no chart. */
    worthDrawing: used.length + notUsed.length + leftOut.length > 1,
  };
}

type WeighIns = ReturnType<typeof weighInsOf>;

const WEIGH_INS = 'Your weigh-ins';

/**
 * The weigh-ins as dots and the line the change is read along; and, where the weight trend
 * disagrees with them, the trend dashed, so it shows how far behind it is. Every mark is in the key.
 */
function WeighInsCard({ b, data }: { b: Bmr; data: WeighIns }) {
  return (
    <section className={styles.card}>
      <p className="label">{WEIGH_INS}</p>
      <WeighInsChart data={data} label={`Chart: ${WEIGH_INS}`} />
      <Key
        items={[
          data.used.length > 0 && {
            mark: 'dot',
            colour: 'var(--color-accent-light)',
            label:
              data.notUsed.length === 0 && data.leftOut.length === 0 ? 'your weigh-ins' : 'weigh-ins used',
          },
          data.lines.length > 0 && {
            mark: 'line',
            colour: 'var(--color-chart-weight)',
            label: data.fromWeighIns
              ? 'the change read from them'
              : 'the change, read from your weight trend',
          },
          data.notUsed.length > 0 && {
            mark: 'hollowDot',
            colour: 'var(--color-text-muted)',
            label: 'not used',
          },
          data.leftOut.length > 0 && {
            mark: 'cross',
            colour: 'var(--color-status-warning)',
            label: 'left out',
          },
          data.toCheck && { mark: 'ring', colour: 'var(--color-status-warning)', label: 'worth checking' },
          trendAcross(data).length > 1 && {
            mark: 'dashed',
            colour: 'var(--color-text-muted)',
            label: 'your weight trend',
          },
        ]}
      />
      {b.weighInsNote && <p className="muted caption">{b.weighInsNote}</p>}
    </section>
  );
}

/** The days the chart covers: the weigh-ins set them, and the trend is drawn only across them. */
function daysShown(data: WeighIns): { first: number; last: number } | null {
  const days = [...data.used, ...data.notUsed, ...data.leftOut, ...data.lines.flat()].map((p) => p.day);
  return days.length === 0 ? null : { first: Math.min(...days), last: Math.max(...days) };
}

function trendAcross(data: WeighIns): Point[] {
  const shown = daysShown(data);
  if (!shown) return [];
  return data.trend.filter((p) => p.day >= shown.first && p.day <= shown.last).sort((a, c) => a.day - c.day);
}

const CHART_HEIGHT = 150;

function WeighInsChart({ data, label }: { data: WeighIns; label: string }) {
  const { ref, width } = useWidth<HTMLDivElement>(320);
  // The weigh-ins come in the body-weight unit (FR-MEAS-02).
  const unit = symbol(useBodyUnit());
  const clip = useId();
  const shown = daysShown(data);
  if (!shown) return null;
  const { used, notUsed, leftOut, toCheck, lines } = data;
  const { first, last } = shown;
  const span = Math.max(1, last - first);
  const trend = trendAcross(data);

  // The weigh-ins and the line through them set the scale.
  let values = [...used, ...notUsed, ...lines.flat()].map((p) => p.kg);
  const trendKg = trend.map((p) => p.kg);
  const leftOutKg = leftOut.map((p) => p.kg);
  if (values.length === 0) values = trendKg;
  if (values.length === 0) values = leftOutKg;
  let lo = Math.min(...values);
  let hi = Math.max(...values);
  // A weigh-in left out joins the scale when it's near it. A slip far off would flatten everything
  // else, so it's pinned to the edge instead. The weight trend, where it's drawn, always joins: how
  // far it sits from the weigh-ins is what the picture is there to show.
  const reach = Math.max(1.5, hi - lo);
  const joining = [...leftOutKg.filter((kg) => kg >= lo - reach && kg <= hi + reach), ...trendKg];
  lo = Math.min(lo, ...joining);
  hi = Math.max(hi, ...joining);
  if (hi - lo < 1) {
    const mid = (hi + lo) / 2;
    lo = mid - 0.5;
    hi = mid + 0.5;
  }
  const step = niceStep((hi - lo) / 3, [0.5, 1, 2, 5, 10, 20, 50]);
  // Room above and below, so no dot or line sits on the chart's edge.
  const room = (hi - lo) * 0.08;
  lo -= room;
  hi += room;

  const left = 50;
  const right = 4;
  const top = 10;
  const bottom = 22;
  // Room at each end, so a dot on the first or last day clears the labels.
  const inset = 8;
  const w = width - left - right;
  const h = CHART_HEIGHT - top - bottom;
  const x = (day: number) => left + inset + ((w - 2 * inset) * (day - first)) / span;
  const y = (kg: number) => top + h - ((kg - lo) / (hi - lo)) * h;
  const grid: number[] = [];
  for (let v = Math.ceil(lo / step) * step; v <= hi + step / 100; v += step) grid.push(v);
  return (
    <div ref={ref} className={styles.chart}>
      <svg
        width={width}
        height={CHART_HEIGHT}
        viewBox={`0 0 ${width} ${CHART_HEIGHT}`}
        role="img"
        aria-label={label}
      >
        {grid.map((v) => (
          <g key={v}>
            <line x1={left} x2={left + w} y1={y(v)} y2={y(v)} className={styles.grid} />
            <text x={left - 8} y={y(v) + 4} textAnchor="end" className={styles.tick}>
              {step < 1 ? oneDp(v) : whole(v)} {unit}
            </text>
          </g>
        ))}
        <clipPath id={clip}>
          <rect x={left - 1} y={top - 1} width={w + 2} height={h + 2} />
        </clipPath>
        {trend.length > 1 && (
          <path
            clipPath={`url(#${clip})`}
            d={trend
              .map((p, i) => `${i === 0 ? 'M' : 'L'}${x(p.day).toFixed(1)},${y(p.kg).toFixed(1)}`)
              .join(' ')}
            className={styles.trendLine}
          />
        )}
        {lines.map(([from, to]) => (
          <line
            key={`l${from.day}`}
            x1={x(from.day)}
            y1={y(from.kg)}
            x2={x(to.day)}
            y2={y(to.kg)}
            className={styles.changeLine}
          />
        ))}
        {notUsed.map((p) => (
          <circle key={`n${p.day}`} cx={x(p.day)} cy={y(p.kg)} r={3.5} className={styles.notUsedDot} />
        ))}
        {used.map((p) => (
          <circle key={`u${p.day}`} cx={x(p.day)} cy={y(p.kg)} r={3.5} className={styles.weighInDot} />
        ))}
        {toCheck && <circle cx={x(toCheck.day)} cy={y(toCheck.kg)} r={8} className={styles.toCheck} />}
        {leftOut.map((p) => {
          const pinned = p.kg < lo || p.kg > hi;
          const cx = x(p.day);
          const cy = pinned ? (p.kg > hi ? top + 5 : top + h - 5) : y(p.kg);
          const onRight = cx < left + w * 0.6;
          return (
            <g key={`o${p.day}`}>
              <path
                d={`M${cx - 4} ${cy - 4} L${cx + 4} ${cy + 4} M${cx - 4} ${cy + 4} L${cx + 4} ${cy - 4}`}
                className={styles.leftOut}
              />
              {/* Off the scale: say what it was beside the mark. */}
              {pinned && (
                <text
                  x={onRight ? cx + 9 : cx - 9}
                  y={cy + 4}
                  textAnchor={onRight ? 'start' : 'end'}
                  className={styles.leftOutText}
                >
                  {weighInText(p.kg)} {unit} {p.kg > hi ? '↑' : '↓'}
                </text>
              )}
            </g>
          );
        })}
        <text x={left + inset - 4} y={CHART_HEIGHT - 4} className={styles.tick}>
          {dayOf(first)}
        </text>
        {last > first && (
          <text x={left + w} y={CHART_HEIGHT - 4} textAnchor="end" className={styles.tick}>
            {dayOf(last)}
          </text>
        )}
      </svg>
    </div>
  );
}

// ---------------------------------------------------------------------------
// How it moved: yesterday, what these days say, and today

/** The rows the server sends that have a number to draw. */
export function scaleRows(b: Bmr): (ScaleRow & { value: number })[] {
  return (b.scale ?? []).filter((row): row is ScaleRow & { value: number } => row.value != null);
}

const rowText = (row: ScaleRow) =>
  row.plusMinus == null ? kcal(row.value) : `${kcal(row.value)}, give or take ${kcal(row.plusMinus)}`;

/**
 * The rows the server sends, on one scale: the figure the day before, what these days say on their
 * own and the figure now, each with its give or take as a bar. The range expected is drawn only for
 * a figure flagged as outside it, where the sheet's words name it. Each row keeps its marks to its
 * own strip, clear of the words above it.
 */
function ScaleCard({ b }: { b: Bmr }) {
  const rows = scaleRows(b);
  const range = b.flag != null && b.bandLow != null && b.bandHigh != null;
  const colour = (row: ScaleRow) =>
    row.role === 'BEFORE'
      ? 'var(--color-text-muted)'
      : row.role === 'FIGURE'
        ? 'var(--color-text-primary)'
        : doubted(b)
          ? 'var(--color-status-warning)'
          : 'var(--color-accent-light)';

  const ends = rows.flatMap((r) => [r.value - (r.plusMinus ?? 0), r.value + (r.plusMinus ?? 0)]);
  if (range) ends.push(b.bandLow!, b.bandHigh!);
  let lo = Math.min(...ends);
  let hi = Math.max(...ends);
  if (hi - lo < 200) {
    const mid = (hi + lo) / 2;
    lo = mid - 100;
    hi = mid + 100;
  }
  // The scale runs between round numbers, so there's a label at each end of it.
  const step = niceStep((hi - lo) / 5, [50, 100, 200, 250, 500, 1000, 2000, 5000]);
  lo = Math.floor(lo / step) * step;
  hi = Math.ceil(hi / step) * step;
  const ticks: number[] = [];
  for (let v = lo; v <= hi + step / 100; v += step) ticks.push(v);
  // Every tick is marked; with many, every other one is labelled.
  const labelled = ticks.length > 6 ? ticks.filter((_, i) => i % 2 === 0) : ticks;
  const at = (v: number) => `${(((v - lo) / (hi - lo)) * 100).toFixed(2)}%`;
  const wide = (from: number, to: number) => `${(((to - from) / (hi - lo)) * 100).toFixed(2)}%`;
  const heading = rows.length > 1 ? 'How it moved' : 'How sure it is';
  return (
    <section className={styles.card}>
      <p className="label">{heading}</p>
      <div className={styles.scale}>
        {rows.map((row) => (
          <div
            key={row.role ?? row.label}
            className={
              row.role === 'FIGURE' ? `${styles.scaleRow} ${styles.scaleRowStrong}` : styles.scaleRow
            }
          >
            <p>
              <span>{row.label}</span>
              <span>{rowText(row)}</span>
            </p>
            <div
              className={styles.scaleTrack}
              style={{ '--term': colour(row) } as CSSProperties}
              aria-hidden="true"
            >
              {range && (
                <span
                  className={styles.scaleBand}
                  style={{ left: at(b.bandLow!), width: wide(b.bandLow!, b.bandHigh!) }}
                />
              )}
              {row.plusMinus != null && row.plusMinus > 0 && (
                <span
                  className={styles.scaleGive}
                  style={{
                    left: at(row.value - row.plusMinus),
                    width: wide(row.value - row.plusMinus, row.value + row.plusMinus),
                  }}
                />
              )}
              <span className={styles.scaleTick} style={{ left: at(row.value) }} />
            </div>
          </div>
        ))}
        <div className={styles.scaleAxis} aria-hidden="true">
          {labelled.map((v) => (
            <span
              key={v}
              className={v === lo ? styles.scaleAxisFirst : v === hi ? styles.scaleAxisLast : undefined}
              style={{ left: at(v) }}
            >
              {kcal(v)}
            </span>
          ))}
        </div>
      </div>
      {range && (
        <Key
          items={[
            {
              mark: 'band',
              colour: 'var(--color-accent-light)',
              label: `the range expected, ${toTen(b.bandLow!)} to ${toTen(b.bandHigh!)}`,
            },
          ]}
        />
      )}
      {b.movedNote && <p className="muted caption">{b.movedNote}</p>}
      {b.giveOrTakeNote && <p className="muted caption">{b.giveOrTakeNote}</p>}
    </section>
  );
}

// ---------------------------------------------------------------------------
// The figure over the last weeks

interface FigureDay {
  day: number;
  estimate: number;
  plusMinus: number | null;
  held: boolean;
}

function historyDays(b: Bmr): FigureDay[] {
  return (b.history ?? []).flatMap((d) => {
    const day = dayNumber(d.date);
    return day == null || d.estimate == null
      ? []
      : [{ day, estimate: d.estimate, plusMinus: d.plusMinus ?? null, held: !!d.held }];
  });
}

/** The figure's range over the days, give or take included. */
function historyRange(days: FigureDay[]): [number, number] {
  const values = days.flatMap((d) => [d.estimate - (d.plusMinus ?? 0), d.estimate + (d.plusMinus ?? 0)]);
  return [Math.min(...values), Math.max(...values)];
}

/**
 * Whether the figure it starts from is drawn with the line: near enough to share its scale, and not
 * under the line itself all the way along.
 */
function startShown(b: Bmr, days: FigureDay[]): boolean {
  const start = b.prior;
  if (start == null || days.length === 0) return false;
  if (days.every((d) => Math.abs(d.estimate - start) < 10)) return false;
  const [lo, hi] = historyRange(days);
  const reach = Math.max(300, hi - lo);
  return start >= lo - reach && start <= hi + reach;
}

/**
 * The figure day by day: a line with its give or take as a band, the figure it starts from dashed
 * where the line has left it, and the days too far out to count.
 */
function HistoryCard({ b }: { b: Bmr }) {
  const days = historyDays(b);
  const gives = days.some((d) => d.plusMinus != null);
  const anyDoubted = days.some((d) => d.held);
  const heading = b.historyTitle ?? '';
  return (
    <section className={styles.card}>
      <p className="label">{heading}</p>
      <HistoryChart b={b} days={days} label={`Chart: ${heading}`} />
      <Key
        items={[
          { mark: 'line', colour: 'var(--color-chart-weight)', label: 'your resting burn' },
          gives && { mark: 'band', colour: 'var(--color-accent-light)', label: 'its give or take' },
          startShown(b, days) && {
            mark: 'dashed',
            colour: 'var(--color-chart-reference)',
            // Named as the top of the sheet names it, never by two names.
            label:
              (b.priorFromProfile ?? true)
                ? `the usual figure for your height, weight, age and sex, ${kcal(b.prior)}`
                : `the starting figure you set, ${kcal(b.prior)}`,
          },
          anyDoubted && {
            mark: 'dot',
            colour: 'var(--color-status-warning)',
            label: (b.fromWeighIns ?? true) ? 'days too far out to count' : 'days held to the range expected',
          },
        ]}
      />
      {/* What the line is, where it shows the figure leaving what it started from: the estimate
          settling, not a body that changed in a fortnight. */}
      {b.historyNote && <p className="muted caption">{b.historyNote}</p>}
    </section>
  );
}

const HISTORY_HEIGHT = 170;

function HistoryChart({ b, days, label }: { b: Bmr; days: FigureDay[]; label: string }) {
  const { ref, width } = useWidth<HTMLDivElement>(320);
  if (days.length < 2) return null;
  const first = days[0]!;
  const last = days[days.length - 1]!;
  const span = Math.max(1, last.day - first.day);
  const start = startShown(b, days) ? b.prior! : null;
  let [lo, hi] = historyRange(days);
  if (start != null) {
    lo = Math.min(lo, start);
    hi = Math.max(hi, start);
  }
  const step = niceStep((hi - lo + 100) / 4, [50, 100, 200, 250, 500, 1000, 2000]);
  lo = Math.floor((lo - step / 4) / step) * step;
  hi = Math.ceil((hi + step / 4) / step) * step;

  const left = 44;
  // Room for the dot that ends the line.
  const right = 10;
  const top = 8;
  const bottom = 20;
  const w = width - left - right;
  const h = HISTORY_HEIGHT - top - bottom;
  const x = (d: FigureDay) => left + (w * (d.day - first.day)) / span;
  const y = (v: number) => top + h - ((v - lo) / (hi - lo)) * h;
  const grid: number[] = [];
  for (let v = lo; v <= hi + 0.1; v += step) grid.push(v);
  const at = (d: FigureDay, v: number) => `${x(d).toFixed(1)},${y(v).toFixed(1)}`;
  // The give or take, as a band either side of the line, over each run of days that has one. A day
  // whose figure is flagged has none.
  const bands: string[] = [];
  for (let i = 0; i < days.length; i++) {
    if (days[i]!.plusMinus == null) continue;
    let end = i;
    while (end + 1 < days.length && days[end + 1]!.plusMinus != null) end++;
    const run = days.slice(i, end + 1);
    if (run.length > 1) {
      bands.push(
        `M${[
          ...run.map((d) => at(d, d.estimate + d.plusMinus!)),
          ...[...run].reverse().map((d) => at(d, d.estimate - d.plusMinus!)),
        ].join(' L')} Z`,
      );
    }
    i = end;
  }
  return (
    <div ref={ref} className={styles.chart}>
      <svg
        width={width}
        height={HISTORY_HEIGHT}
        viewBox={`0 0 ${width} ${HISTORY_HEIGHT}`}
        role="img"
        aria-label={label}
      >
        {grid.map((v) => (
          <g key={v}>
            <line x1={left} x2={left + w} y1={y(v)} y2={y(v)} className={styles.grid} />
            <text x={left - 6} y={y(v) + 4} textAnchor="end" className={styles.tick}>
              {whole(v)}
            </text>
          </g>
        ))}
        {start != null && (
          <line x1={left} x2={left + w} y1={y(start)} y2={y(start)} className={styles.priorLine} />
        )}
        {bands.map((d) => (
          <path key={d} d={d} className={styles.giveBand} />
        ))}
        <path d={`M${days.map((d) => at(d, d.estimate)).join(' L')}`} className={styles.figureLine} />
        {days
          .filter((d) => d.held)
          .map((d) => (
            <circle key={d.day} cx={x(d)} cy={y(d.estimate)} r={3} className={styles.heldDot} />
          ))}
        {!last.held && <circle cx={x(last)} cy={y(last.estimate)} r={5} className={styles.figureEnd} />}
        <text x={left} y={HISTORY_HEIGHT - 4} className={styles.tick}>
          {dayOf(first.day)}
        </text>
        <text x={left + w} y={HISTORY_HEIGHT - 4} textAnchor="end" className={styles.tick}>
          {dayOf(last.day)}
        </text>
      </svg>
    </div>
  );
}
