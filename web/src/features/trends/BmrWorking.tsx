import { useId, type CSSProperties, type ReactNode } from 'react';
import { Info, TriangleAlert } from 'lucide-react';
import type { components } from '../../api/schema';
import { parseIsoDate } from '../../lib/dates';
import { change, oneDp, weighIn as weighInText, whole } from '../../lib/format';
import type { Explanation } from './data';
import { useWidth } from './useWidth';
import styles from './Working.module.css';

type Bmr = components['schemas']['BmrWorking'];
type InputDay = components['schemas']['InputDay'];
type HistoryDay = components['schemas']['BmrHistoryDay'];

const kcal = (value: number | null | undefined) => whole(value);
const days = (count: number) => (count === 1 ? '1 day' : `${count} days`);
const dayMonth = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });
const weekday = new Intl.DateTimeFormat('en-AU', { weekday: 'short' });

function dayText(iso: string | null | undefined): string {
  const date = parseIsoDate(iso);
  return date ? dayMonth.format(date) : '';
}

/** A date as a whole number of days, so a day is a day whatever the clocks do. */
function dayNumber(iso: string | null | undefined): number | null {
  const date = parseIsoDate(iso);
  return date ? Math.round(Date.UTC(date.getFullYear(), date.getMonth(), date.getDate()) / 86_400_000) : null;
}

const dayOf = (number: number) => dayMonth.format(new Date(number * 86_400_000 + 43_200_000));

/** Whether what these days say is flagged: too far from the figure to be right, or a figure outside the expected range. */
const flagged = (b: Bmr) => !!b.held || b.flag != null;

/** The smallest of the steps that's at least `raw`: a round gap between a chart's grid lines. */
const niceStep = (raw: number, steps: number[]) => steps.find((s) => s >= raw) ?? steps[steps.length - 1]!;

// ---------------------------------------------------------------------------
// How sure it is, and what to do

/**
 * How much the figure can be leaned on, as bars and words, with its give or take; or what's flagged
 * about it. It sits under the figure, so it shows before the working is opened.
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
      <span className={styles.strength} aria-hidden="true">
        {[1, 2, 3].map((bar) => (
          <span key={bar} className={bar <= level ? styles.strengthOn : undefined} />
        ))}
      </span>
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

/**
 * Resting burn's working above the fold (FR-TRD-06, as on the phone): why the figure is what it is
 * in two lines, anything about the weigh-ins, the one thing to do, and the one equation it's solved
 * from. The server writes the sentences; this lays them out.
 */
export function BmrAnswer({ explanation }: { explanation: Explanation }) {
  const b = explanation.bmr!;
  return (
    <div className={styles.picture}>
      {(b.why ?? []).map((line) => (
        <p key={line} className={styles.why}>
          {line}
        </p>
      ))}
      {(b.weighInNotes ?? []).map((note) => (
        <WorkingNote key={note}>{note}</WorkingNote>
      ))}
      {b.next && (
        <div className={styles.next}>
          <p className="label">Next</p>
          <p>{b.next}</p>
        </div>
      )}
      <EquationCard b={b} />
      {/* The weigh-ins come up front when there's something to see in them: one left out or worth
          checking, a change too fast to be fat, a smoothed weight that disagrees. Otherwise they wait
          in the full working. */}
      {weighInsUpFront(explanation) && <WeighInsCard explanation={explanation} />}
    </div>
  );
}

/**
 * Resting burn's full working, behind a click: a picture for each term of the equation (the weight
 * change, the days eaten and active are averaged over, and resting itself: what these days say
 * against the figure), then the last 4 weeks.
 */
export function BmrFullWorking({ explanation }: { explanation: Explanation }) {
  const b = explanation.bmr!;
  return (
    <div className={styles.picture}>
      {!weighInsUpFront(explanation) && weighInsOf(explanation).hasPoints && (
        <WeighInsCard explanation={explanation} />
      )}
      {daysOf(explanation).length > 0 && <DaysCard explanation={explanation} />}
      {(b.estimate != null || b.observed != null) && <ScaleCard b={b} />}
      {(b.history?.length ?? 0) > 1 && <HistoryCard b={b} />}
    </div>
  );
}

// ---------------------------------------------------------------------------
// The one equation

const WHAT =
  'Resting burn is what your body uses in a day apart from activity. It isn’t measured: it’s the number that makes the rest add up.';

function EquationCard({ b }: { b: Bmr }) {
  const period = b.periodFrom != null && b.periodTo != null;
  const weighIns = b.weighIns?.length ?? 0;
  return (
    <section className={styles.card}>
      <p className="label">
        {period ? `An average day, ${dayText(b.periodFrom)} to ${dayText(b.periodTo)}` : 'An average day'}
      </p>
      <BmrEquation b={b} />
      {/* The figure up top is where these days are taking it, so the sum's own answer is named as
          these days'. */}
      <p className="muted caption">
        {b.observed == null ? WHAT : `${WHAT} Over these days, that’s ${kcal(b.observed)}.`}
      </p>
      <p className="muted caption">
        {period
          ? `kcal a day · ${b.daysLogged ?? 0} of ${b.periodDays ?? 0} days logged · ${
              weighIns === 1 ? '1 weigh-in' : `${weighIns} weigh-ins`
            } · weight ${change(b.weightChange, 2)} kg`
          : 'Your own numbers go here once there’s a weight change to measure.'}
      </p>
    </section>
  );
}

interface Term {
  value: string;
  label: string;
  colour: string;
}

const UNKNOWN = 'var(--color-text-muted)';

/**
 * The one equation resting burn is solved from, as tiles: eaten − (resting + active) = weight
 * change, each a day over the days between the weigh-ins. Resting and active sit together as what
 * was burned, and resting, the one that isn't measured, is the tile that stands out. A term with
 * nothing to put in it yet is a question mark.
 */
export function BmrEquation({ b }: { b: Bmr }) {
  const term = (value: string | null, label: string, colour: string): Term => ({
    value: value ?? '?',
    label,
    colour: value == null ? UNKNOWN : colour,
  });
  const warning = flagged(b) && b.observed != null;
  const eaten = term(b.meanIntake == null ? null : kcal(b.meanIntake), 'eaten', 'var(--color-entry-in)');
  const resting = term(
    b.observed == null ? null : kcal(b.observed),
    'resting',
    warning ? 'var(--color-status-warning)' : 'var(--color-accent-light)',
  );
  const active = term(b.meanActive == null ? null : kcal(b.meanActive), 'active', 'var(--color-entry-out)');
  const weight = term(
    b.impliedBalance == null ? null : change(b.impliedBalance, 0),
    'weight change',
    'var(--color-chart-weight)',
  );
  const burned = b.observed != null && b.meanActive != null ? b.observed + b.meanActive : null;
  return (
    <div
      className={styles.bmrEquation}
      role="img"
      aria-label={`Eaten ${eaten.value}, less resting ${resting.value} and active ${active.value}, is a weight change of ${weight.value}, in kcal a day`}
    >
      <TermTile term={eaten} />
      <span className={styles.operator}>−</span>
      <div className={styles.burned}>
        <span className="muted caption">{burned == null ? 'burned' : `burned ${kcal(burned)}`}</span>
        <div className={styles.burnedTerms}>
          <TermTile term={resting} filled={b.observed != null} />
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
  return (
    <span
      className={filled ? `${styles.term} ${styles.termFilled}` : styles.term}
      style={{ '--term': term.colour } as CSSProperties}
    >
      <strong>{term.value}</strong>
      <span className="muted caption">{term.label}</span>
    </span>
  );
}

// ---------------------------------------------------------------------------
// Keys

type Mark =
  | 'dot'
  | 'faintDot'
  | 'ring'
  | 'cross'
  | 'line'
  | 'dashed'
  | 'dotted'
  | 'band'
  | 'square'
  | 'dashedSquare'
  | 'faintSquare';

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
    case 'faintDot':
      shape = <circle cx={7} cy={6} r={3} {...stroke} strokeWidth={1.2} opacity={0.6} />;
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
    case 'dotted':
      shape = <path d="M7 0 V12" {...stroke} strokeWidth={1} strokeDasharray="1.5 3" strokeLinecap="butt" />;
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
  }
  return (
    <svg className={styles.mark} viewBox="0 0 14 12" aria-hidden="true">
      {shape}
    </svg>
  );
}

// ---------------------------------------------------------------------------
// Weight change: the weigh-ins and the line through them

interface Point {
  day: number;
  kg: number;
}

function point(date: string | null | undefined, kg: number | null | undefined): Point | null {
  const day = dayNumber(date);
  return day == null || kg == null ? null : { day, kg };
}

/** What the weigh-ins chart draws. */
function weighInsOf(e: Explanation) {
  const b = e.bmr!;
  const known = new Set<string>();
  /** The weigh-ins the change is read from. */
  const used: Point[] = [];
  /** Weigh-ins left out as slips or strays. */
  const leftOut: Point[] = [];
  for (const [list, into] of [
    [b.weighIns ?? [], used],
    [b.weighInsLeftOut ?? [], leftOut],
  ] as const) {
    for (const w of list) {
      const p = point(w.date, w.kg);
      if (!p) continue;
      into.push(p);
      known.add(w.date!);
    }
  }
  /** Weights filled in later, which aren't weigh-ins. */
  const filled: Point[] = [];
  /** The smoothed weight, day by day. */
  const smoothed: Point[] = [];
  for (const d of e.inputs ?? []) {
    const trend = point(d.date, d.trend);
    if (trend) smoothed.push(trend);
    const weight = point(d.date, d.weighIn);
    if (weight && !known.has(d.date ?? '')) filled.push(weight);
  }
  const from = point(b.periodFrom, b.weightStart);
  const to = point(b.periodTo, b.weightEnd);
  return {
    used,
    leftOut,
    filled,
    smoothed: smoothed.sort((a, c) => a.day - c.day),
    /** Whether the smoothed weight sits away from the weigh-ins, which the working then points out. */
    smoothedOff: !!b.smoothedOff,
    /** One of the weigh-ins used that sits well off the line through the others. */
    toCheck: point(b.weighInToCheck?.date, b.weighInToCheck?.kg),
    /** The change as it's read: from the weight at the first day to the last. */
    line: from && to ? ([from, to] as const) : null,
    hasPoints: used.length > 0 || leftOut.length > 0 || filled.length > 0,
  };
}

/**
 * Whether there's something to see in the weigh-ins, so their picture goes above the fold: a note
 * about them, or one the sheet asks to be checked.
 */
function weighInsUpFront(e: Explanation): boolean {
  const b = e.bmr!;
  return ((b.weighInNotes?.length ?? 0) > 0 || b.weighInToCheck != null) && weighInsOf(e).hasPoints;
}

const CHART_HEIGHT = 150;

/**
 * The weigh-ins as dots, the change read from them as a line, and the smoothed weight dashed, so it
 * shows where the two disagree.
 */
function WeighInsCard({ explanation }: { explanation: Explanation }) {
  const b = explanation.bmr!;
  const data = weighInsOf(explanation);
  const measured = b.weightChange != null && b.periodDays != null && b.periodDays > 0;
  const heading = measured
    ? `Weight change · ${change(b.weightChange, 2)} kg in ${days(b.periodDays!)}`
    : 'Your weigh-ins';
  const fromWeighIns = b.fromWeighIns ?? true;
  return (
    <section className={styles.card}>
      <p className="label">{heading}</p>
      <WeighInsChart data={data} label={`Chart: ${heading}`} />
      <Key
        items={[
          { mark: 'dot', colour: 'var(--color-accent-light)', label: 'your weigh-ins' },
          data.line && {
            mark: 'line',
            colour: 'var(--color-chart-weight)',
            label: fromWeighIns ? 'the change read from them' : 'the change, read from your smoothed weight',
          },
          data.smoothed.length > 1 && {
            mark: 'dashed',
            colour: 'var(--color-text-muted)',
            label: 'your smoothed weight',
          },
          data.leftOut.length > 0 && {
            mark: 'cross',
            colour: 'var(--color-status-warning)',
            label: 'left out',
          },
          data.toCheck && { mark: 'ring', colour: 'var(--color-status-warning)', label: 'worth checking' },
          data.filled.length > 0 && {
            mark: 'faintDot',
            colour: 'var(--color-text-muted)',
            label: 'filled in later, not used',
          },
        ]}
      />
      {measured && b.impliedBalance != null && (
        <p className="muted caption">
          A kilo of body weight is about {kcal(b.kcalPerKg)} kcal, so {change(b.weightChange, 2)} kg in{' '}
          {days(b.periodDays!)} is {change(b.impliedBalance, 0)} kcal a day.
        </p>
      )}
    </section>
  );
}

function WeighInsChart({ data, label }: { data: ReturnType<typeof weighInsOf>; label: string }) {
  const { ref, width } = useWidth<HTMLDivElement>(320);
  const clip = useId();
  const { used, leftOut, filled, smoothed, toCheck, line } = data;
  const ends = line ? [line[0], line[1]] : [];
  const dates = [...used, ...leftOut, ...filled, ...smoothed, ...ends].map((p) => p.day);
  if (dates.length === 0) return null;
  // The weigh-ins and the change read from them set the scale.
  let values = [...used, ...filled, ...ends].map((p) => p.kg);
  const smoothedKg = smoothed.map((p) => p.kg);
  const leftOutKg = leftOut.map((p) => p.kg);
  if (values.length === 0) values = smoothedKg;
  if (values.length === 0) values = leftOutKg;
  const first = Math.min(...dates);
  const last = Math.max(...dates);
  const span = Math.max(1, last - first);
  let lo = Math.min(...values);
  let hi = Math.max(...values);
  // A weigh-in left out joins the scale when it's near it. A slip far off would flatten everything
  // else, so it's pinned to the edge instead. The smoothed weight joins where it's near too, and
  // runs off the edge where a slip has thrown it; unless it sits away from the weigh-ins throughout,
  // which is then what the picture is there to show.
  const reach = Math.max(1.5, hi - lo);
  const joining = [
    ...[...leftOutKg, ...smoothedKg].filter((kg) => kg >= lo - reach && kg <= hi + reach),
    ...(data.smoothedOff ? smoothedKg : []),
  ];
  lo = Math.min(lo, ...joining);
  hi = Math.max(hi, ...joining);
  if (hi - lo < 1) {
    const mid = (hi + lo) / 2;
    lo = mid - 0.5;
    hi = mid + 0.5;
  }
  const step = niceStep((hi - lo) / 3, [0.5, 1, 2, 5, 10, 20, 50]);
  lo = Math.floor(lo / step) * step;
  hi = Math.ceil(hi / step) * step;

  const left = 50;
  const top = 8;
  const w = width - left - 8;
  const h = CHART_HEIGHT - top - 22;
  const x = (day: number) => left + (w * (day - first)) / span;
  const y = (kg: number) => top + h - ((kg - lo) / (hi - lo)) * h;
  const lines: number[] = [];
  for (let v = lo; v <= hi + step / 100; v += step) lines.push(v);
  return (
    <div ref={ref} className={styles.chart}>
      <svg
        width={width}
        height={CHART_HEIGHT}
        viewBox={`0 0 ${width} ${CHART_HEIGHT}`}
        role="img"
        aria-label={label}
      >
        {lines.map((v) => (
          <g key={v}>
            <line x1={left} x2={left + w} y1={y(v)} y2={y(v)} className={styles.grid} />
            <text x={left - 8} y={y(v) + 4} textAnchor="end" className={styles.tick}>
              {step < 1 ? oneDp(v) : whole(v)} kg
            </text>
          </g>
        ))}
        {/* The days the change is measured across. */}
        {line && (
          <rect
            x={x(line[0].day)}
            y={top}
            width={Math.max(0, x(line[1].day) - x(line[0].day))}
            height={h}
            className={styles.period}
          />
        )}
        <clipPath id={clip}>
          <rect x={left - 1} y={top - 1} width={w + 2} height={h + 2} />
        </clipPath>
        {smoothed.length > 1 && (
          <path
            clipPath={`url(#${clip})`}
            d={smoothed
              .map((p, i) => `${i === 0 ? 'M' : 'L'}${x(p.day).toFixed(1)},${y(p.kg).toFixed(1)}`)
              .join(' ')}
            className={styles.smoothed}
          />
        )}
        {filled.map((p) => (
          <circle key={`f${p.day}`} cx={x(p.day)} cy={y(p.kg)} r={3} className={styles.filledIn} />
        ))}
        {line && (
          <line
            x1={x(line[0].day)}
            y1={y(line[0].kg)}
            x2={x(line[1].day)}
            y2={y(line[1].kg)}
            className={styles.changeLine}
          />
        )}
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
                  {weighInText(p.kg)} kg {p.kg > hi ? '↑' : '↓'}
                </text>
              )}
            </g>
          );
        })}
        <text x={left} y={CHART_HEIGHT - 4} className={styles.tick}>
          {dayOf(first)}
        </text>
        <text x={left + w} y={CHART_HEIGHT - 4} textAnchor="end" className={styles.tick}>
          {dayOf(last)}
        </text>
      </svg>
    </div>
  );
}

// ---------------------------------------------------------------------------
// Eaten and active: the days they're averaged over

type DayKind = 'logged' | 'later' | 'none' | 'open';

/**
 * The days between the weigh-ins, or for a method that reads the smoothed weight, every day it looks
 * back over.
 */
function daysOf(e: Explanation): InputDay[] {
  const b = e.bmr!;
  const weighIns = b.fromWeighIns ?? true;
  // Dates as the API sends them sort as text. Between the weigh-ins, the last one's own day isn't
  // among them; the days a method looks back over include the last.
  const from = weighIns ? b.periodFrom : e.window?.from;
  const to = weighIns ? b.periodTo : e.window?.to;
  if (from == null || to == null) return [];
  return (e.inputs ?? []).filter(
    (d) => d.date != null && d.date >= from && (weighIns ? d.date < to : d.date <= to),
  );
}

function dayKind(d: InputDay): DayKind {
  const closed = d.status === 'CLOSED' || d.status === 'RECONSTRUCTED';
  const counted = d.counted ?? false;
  if (d.status === 'RECONSTRUCTED' || (!counted && closed && d.intake != null)) return 'later';
  if (counted) return 'logged';
  return d.status === 'OPEN' ? 'open' : 'none';
}

/** The days eaten and active are averaged over: logged on the day, filled in later, or not logged. */
function DaysCard({ explanation }: { explanation: Explanation }) {
  const b = explanation.bmr!;
  const all = daysOf(explanation);
  const kinds = all.map(dayKind);
  const count = (kind: DayKind) => kinds.filter((k) => k === kind).length;
  const compact = all.length > 10;
  return (
    <section className={styles.card}>
      <p className="label">
        Eaten and active · {count('logged')} of {all.length} days logged
      </p>
      <div
        className={compact ? styles.daySquares : `${styles.daySquares} ${styles.daySquaresWide}`}
        aria-hidden="true"
      >
        {all.map((d, i) => (
          <span key={d.date} className={styles[`day_${kinds[i]!}`]}>
            {compact ? '' : weekday.format(parseIsoDate(d.date)!).slice(0, 1)}
          </span>
        ))}
      </div>
      {/* The key counts each kind, so no sentence has to. */}
      <Key
        items={[
          { mark: 'square', colour: 'var(--color-entry-in)', label: `${count('logged')} logged on the day` },
          count('later') > 0 && {
            mark: 'dashedSquare',
            colour: 'var(--color-text-muted)',
            label:
              (b.fromWeighIns ?? true)
                ? `${count('later')} filled in later, not counted`
                : `${count('later')} filled in later`,
          },
          count('none') > 0 && {
            mark: 'faintSquare',
            colour: 'var(--color-text-muted)',
            label: `${count('none')} not logged`,
          },
          count('open') > 0 && {
            mark: 'faintSquare',
            colour: 'var(--color-text-muted)',
            label: `${count('open')} not finished yet`,
          },
        ]}
      />
      {b.meanIntake != null && b.meanActive != null && (
        <p className="muted caption">
          Eaten {kcal(b.meanIntake)} and active {kcal(b.meanActive)} are the average of the days that count.
        </p>
      )}
      {(b.dayNotes ?? []).map((note) => (
        <p key={note} className="muted caption">
          {note}
        </p>
      ))}
    </section>
  );
}

// ---------------------------------------------------------------------------
// Resting: what these days say, and where that leaves the figure

interface ScaleRow {
  label: string;
  value: number;
  /** How far out it may be either way, or null where that isn't worked out. */
  margin: number | null;
  colour: string;
  strong?: boolean;
}

export function scaleRows(b: Bmr): ScaleRow[] {
  const rows: ScaleRow[] = [];
  const observed = b.observed ?? null;
  const used = b.observedUsed ?? null;
  const raw = b.raw ?? null;
  if (b.previous != null && observed != null) {
    rows.push({
      label: 'The day before',
      value: b.previous,
      margin: b.previousPlusMinus ?? null,
      colour: 'var(--color-text-muted)',
    });
  }
  if (observed != null) {
    rows.push({
      label: 'What these days say',
      value: observed,
      margin: b.observedPlusMinus ?? null,
      colour: flagged(b) ? 'var(--color-status-warning)' : 'var(--color-accent-light)',
    });
  }
  // The earlier method's two extra steps.
  if (observed != null && used != null && Math.abs(used - observed) >= 1) {
    rows.push({
      label: 'Held to the expected range',
      value: used,
      margin: null,
      colour: 'var(--color-accent-light)',
    });
  }
  if (raw != null && Math.abs(raw - (used ?? observed ?? raw)) >= 1) {
    rows.push({
      label: 'Mixed with your starting figure',
      value: raw,
      margin: null,
      colour: 'var(--color-accent-light)',
    });
  }
  if (b.estimate != null) {
    rows.push({
      label: 'Your figure',
      value: b.estimate,
      margin: b.plusMinus ?? null,
      colour: 'var(--color-text-primary)',
      strong: true,
    });
  }
  return rows;
}

const rowText = (row: ScaleRow) =>
  row.margin == null ? kcal(row.value) : `${kcal(row.value)}, give or take ${kcal(row.margin)}`;

/** The figure the day before, what these days say and the figure now, each with its give or take, on one scale. */
function ScaleCard({ b }: { b: Bmr }) {
  const rows = scaleRows(b);
  const ends = rows.flatMap((r) => [r.value - (r.margin ?? 0), r.value + (r.margin ?? 0)]);
  for (const v of [b.bandLow, b.bandHigh, b.prior]) if (v != null) ends.push(v);
  let lo = Math.min(...ends);
  let hi = Math.max(...ends);
  if (hi - lo < 200) {
    const mid = (hi + lo) / 2;
    lo = mid - 100;
    hi = mid + 100;
  }
  const pad = (hi - lo) * 0.04;
  lo -= pad;
  hi += pad;
  const at = (v: number) => `${(((v - lo) / (hi - lo)) * 100).toFixed(2)}%`;
  const wide = (from: number, to: number) => `${(((to - from) / (hi - lo)) * 100).toFixed(2)}%`;
  const step = niceStep((hi - lo) / 4, [50, 100, 200, 250, 500, 1000, 2000, 5000]);
  const ticks: number[] = [];
  for (let v = Math.ceil(lo / step) * step; v <= hi; v += step) ticks.push(v);
  const showMoved =
    (b.fromWeighIns ?? true) &&
    b.moved != null &&
    b.previous != null &&
    b.observed != null &&
    b.estimate != null;
  return (
    <section className={styles.card}>
      <p className="label">
        {b.observed == null ? 'Resting · your figure' : 'Resting · these days and your figure'}
      </p>
      <div className={styles.scale}>
        <div className={styles.scaleRows}>
          {b.bandLow != null && b.bandHigh != null && (
            <span
              className={styles.scaleBand}
              style={{ left: at(b.bandLow), width: wide(b.bandLow, b.bandHigh) }}
              aria-hidden="true"
            />
          )}
          {b.prior != null && (
            <span className={styles.scaleStart} style={{ left: at(b.prior) }} aria-hidden="true" />
          )}
          {rows.map((row) => (
            <div
              key={row.label}
              className={row.strong ? `${styles.scaleRow} ${styles.scaleRowStrong}` : styles.scaleRow}
            >
              <p>
                <span>{row.label}</span>
                <span>{rowText(row)}</span>
              </p>
              <div
                className={styles.scaleTrack}
                style={{ '--term': row.colour } as CSSProperties}
                aria-hidden="true"
              >
                {row.margin != null && row.margin > 0 && (
                  <span
                    className={styles.scaleMargin}
                    style={{
                      left: at(row.value - row.margin),
                      width: wide(row.value - row.margin, row.value + row.margin),
                    }}
                  />
                )}
                <span className={styles.scaleDot} style={{ left: at(row.value) }} />
              </div>
            </div>
          ))}
        </div>
        <div className={styles.scaleAxis} aria-hidden="true">
          {ticks.map((v) => (
            <span key={v} style={{ left: at(v) }}>
              {kcal(v)}
            </span>
          ))}
        </div>
      </div>
      <Key
        items={[
          b.bandLow != null &&
            b.bandHigh != null && {
              mark: 'band',
              colour: 'var(--color-accent-light)',
              label: `expected range, ${kcal(b.bandLow)} to ${kcal(b.bandHigh)}`,
            },
          b.prior != null && {
            mark: 'dotted',
            colour: 'var(--color-text-muted)',
            label: `your starting figure, ${kcal(b.prior)}`,
          },
        ]}
      />
      {showMoved && (
        <p className="muted caption">
          {b.moved! < 0.01
            ? 'Your figure moved less than 1% of the way from the day before towards what these days say.'
            : `Your figure moved ${Math.round(b.moved! * 100)}% of the way from the day before towards what these days say.`}
        </p>
      )}
      {b.marginNote && <p className="muted caption">{b.marginNote}</p>}
    </section>
  );
}

// ---------------------------------------------------------------------------
// The last 4 weeks

const HISTORY_HEIGHT = 170;

/** The last 4 weeks: resting burn as a line with its give or take as a band, and the days too far out to count. */
function HistoryCard({ b }: { b: Bmr }) {
  const all = b.history ?? [];
  const margins = all.some((d) => d.plusMinus != null);
  const anyFlagged = all.some((d) => d.held);
  return (
    <section className={styles.card}>
      <p className="label">Resting · last 4 weeks</p>
      <HistoryChart b={b} />
      <Key
        items={[
          { mark: 'line', colour: 'var(--color-chart-weight)', label: 'your resting burn' },
          margins && { mark: 'band', colour: 'var(--color-accent-light)', label: 'its give or take' },
          anyFlagged && {
            mark: 'dot',
            colour: 'var(--color-status-warning)',
            label: margins ? 'days too far out to count' : 'days held to the expected range',
          },
        ]}
      />
    </section>
  );
}

function HistoryChart({ b }: { b: Bmr }) {
  const { ref, width } = useWidth<HTMLDivElement>(320);
  const all: { day: number; estimate: number; plusMinus: number | null; held: boolean; date: string }[] = [];
  for (const d of b.history ?? ([] as HistoryDay[])) {
    const day = dayNumber(d.date);
    if (day != null && d.estimate != null) {
      all.push({ day, estimate: d.estimate, plusMinus: d.plusMinus ?? null, held: !!d.held, date: d.date! });
    }
  }
  if (all.length < 2) return null;
  const first = all[0]!;
  const last = all[all.length - 1]!;
  const span = Math.max(1, last.day - first.day);
  const start = b.prior ?? null;
  const values = all.flatMap((d) => [d.estimate - (d.plusMinus ?? 0), d.estimate + (d.plusMinus ?? 0)]);
  let lo = Math.min(...values);
  let hi = Math.max(...values);
  // The starting figure joins the scale when it's near the line.
  const reach = Math.max(300, hi - lo);
  if (start != null && start >= lo - reach && start <= hi + reach) {
    lo = Math.min(lo, start);
    hi = Math.max(hi, start);
  }
  const step = niceStep((hi - lo + 100) / 4, [50, 100, 200, 250, 500, 1000, 2000]);
  lo = Math.floor((lo - step / 4) / step) * step;
  hi = Math.ceil((hi + step / 4) / step) * step;

  const left = 44;
  const top = 8;
  const w = width - left - 4;
  const h = HISTORY_HEIGHT - top - 20;
  const x = (day: number) => left + (w * (day - first.day)) / span;
  const y = (v: number) => top + h - ((v - lo) / (hi - lo)) * h;
  const lines: number[] = [];
  for (let v = lo; v <= hi + 0.1; v += step) lines.push(v);
  const at = (d: (typeof all)[number], v: number) => `${x(d.day).toFixed(1)},${y(v).toFixed(1)}`;
  const band = all.every((d) => d.plusMinus != null)
    ? `M${[...all.map((d) => at(d, d.estimate + d.plusMinus!)), ...[...all].reverse().map((d) => at(d, d.estimate - d.plusMinus!))].join(' L')} Z`
    : null;
  return (
    <div ref={ref} className={styles.chart}>
      <svg
        width={width}
        height={HISTORY_HEIGHT}
        viewBox={`0 0 ${width} ${HISTORY_HEIGHT}`}
        role="img"
        aria-label="Chart: Resting · last 4 weeks"
      >
        {lines.map((v) => (
          <g key={v}>
            <line x1={left} x2={left + w} y1={y(v)} y2={y(v)} className={styles.grid} />
            <text x={left - 6} y={y(v) + 4} textAnchor="end" className={styles.tick}>
              {whole(v)}
            </text>
          </g>
        ))}
        {start != null && start >= lo && start <= hi && (
          <>
            <line x1={left} x2={left + w} y1={y(start)} y2={y(start)} className={styles.priorLine} />
            <text x={left + w} y={y(start) - 5} textAnchor="end" className={styles.tick}>
              start {kcal(start)}
            </text>
          </>
        )}
        {/* The give or take, as a band either side of the line. */}
        {band && <path d={band} className={styles.marginBand} />}
        <path d={`M${all.map((d) => at(d, d.estimate)).join(' L')}`} className={styles.figureLine} />
        {all
          .filter((d) => d.held)
          .map((d) => (
            <circle key={d.day} cx={x(d.day)} cy={y(d.estimate)} r={3} className={styles.heldDot} />
          ))}
        {!last.held && <circle cx={x(last.day)} cy={y(last.estimate)} r={5} className={styles.figureEnd} />}
        <text x={left} y={HISTORY_HEIGHT - 4} className={styles.tick}>
          {dayText(first.date)}
        </text>
        <text x={left + w} y={HISTORY_HEIGHT - 4} textAnchor="end" className={styles.tick}>
          {dayText(last.date)}
        </text>
      </svg>
    </div>
  );
}
