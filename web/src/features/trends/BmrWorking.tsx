import type { ReactNode } from 'react';
import type { components } from '../../api/schema';
import { whole } from '../../lib/format';
import type { Explanation } from './data';
import { DayTicks, Equation, SplitBar } from './WorkingPicture';
import styles from './Working.module.css';

type Bmr = components['schemas']['BmrWorking'];
type InputDay = components['schemas']['InputDay'];

const kcal = (value: number | null | undefined) => whole(value);
const percent = (value: number | null | undefined) => `${Math.round((value ?? 0) * 100)}%`;
const kg = (value: number) => Math.abs(value).toFixed(2);

/** Whether this week's sum is below (−1), inside (0) or above (1) the expected range. */
export function sideOf(b: Bmr): number {
  const sum = b.observed;
  if (sum == null || b.bandLow == null || b.bandHigh == null) return 0;
  if (sum < b.bandLow) return -1;
  if (sum > b.bandHigh) return 1;
  return 0;
}

/**
 * Resting burn's working as pictures (FR-TRD-06, as on the phone): this week's sum, what's driving
 * it, how it got to today's figure and the last four weeks. Plain words: "looks back 7 days", never
 * "window".
 */
export function BmrWorking({ explanation }: { explanation: Explanation }) {
  const b = explanation.bmr!;
  const inputs = explanation.inputs ?? [];
  const days = explanation.window?.days ?? inputs.length;
  const steps = pathSteps(b);
  return (
    <div className={styles.picture}>
      <SumCard b={b} days={days} />
      {b.observed != null && <Drivers b={b} inputs={inputs} days={days} />}
      {steps.length > 0 && <Path b={b} steps={steps} />}
      {(b.history?.length ?? 0) > 1 && <History b={b} />}
    </div>
  );
}

/** This week's sum as tiles: eaten − activity − stored = resting burn. */
export function BmrEquation({ b }: { b: Bmr }) {
  if (b.observed == null) return null;
  const stored = b.impliedBalance ?? 0;
  const side = sideOf(b);
  return (
    <Equation
      terms={[
        { value: kcal(b.meanIntake), label: 'eaten', colour: 'var(--color-entry-in)' },
        { value: kcal(b.meanActive), label: 'activity', colour: 'var(--color-entry-out)' },
        {
          value: kcal(Math.abs(stored)),
          label: stored >= 0 ? 'stored as weight' : 'lost from weight',
          colour: 'var(--color-chart-weight)',
        },
      ]}
      operators={['−', stored >= 0 ? '−' : '+']}
      result={{
        value: kcal(b.observed),
        label: 'resting burn',
        colour: side === 0 ? 'var(--color-accent-light)' : 'var(--color-status-warning)',
      }}
      warning={side !== 0}
    />
  );
}

function SumCard({ b, days }: { b: Bmr; days: number }) {
  const side = sideOf(b);
  const stored = b.impliedBalance ?? 0;
  const eaten = { value: b.meanIntake ?? 0, colour: 'var(--color-entry-in)', label: 'eaten' };
  const activity = { value: b.meanActive ?? 0, colour: 'var(--color-entry-out)', label: 'activity' };
  const weight = { value: Math.abs(stored), colour: 'var(--color-chart-weight)', label: 'weight' };
  const resting = {
    value: Math.max(0, b.observed ?? 0),
    colour: 'var(--color-chart-bmr)',
    label: 'resting burn',
  };
  // Where each day's eaten kcal went. Weight lost adds to what was eaten rather than taking from it.
  const rows =
    stored >= 0
      ? [[eaten], [activity, weight, resting]]
      : [
          [eaten, weight],
          [activity, resting],
        ];
  return (
    <section className={styles.section}>
      <p className="label">This week&rsquo;s sum &middot; a day, looking back {days} days</p>
      {b.observed == null ? (
        <p className="muted">No sum this week: {b.gap}.</p>
      ) : (
        <>
          <BmrEquation b={b} />
          <SplitBar rows={rows} />
          <p className="muted caption">
            Where each day&rsquo;s {kcal(b.meanIntake)} kcal went.
            {side < 0 &&
              ` Resting burn should need at least ${kcal(b.bandLow)}, so the sum doesn’t add up: one of its parts is off.`}
            {side > 0 &&
              ` Resting burn shouldn’t need more than ${kcal(b.bandHigh)}, so the sum doesn’t add up: one of its parts is off.`}
          </p>
        </>
      )}
    </section>
  );
}

interface Driver {
  impact: number;
  title: string;
  why: string;
  chart: ReactNode;
  note?: string;
  chip?: string;
}

/** What's driving this week's result, biggest effect first. */
function Drivers({ b, inputs, days }: { b: Bmr; inputs: InputDay[]; days: number }) {
  const lookBack = b.lookBack ?? [];
  const sums = lookBack.map((r) => r.sum).filter((v): v is number => v != null);
  const stored = b.impliedBalance ?? 0;
  const span = Math.max(1, b.trendSpanDays ?? days);
  const kgADay = Math.abs(b.trendChange ?? 0) / span;
  const fast = kgADay >= 0.1;
  const mixShare = 1 - (b.lambda ?? 1);
  const drivers: Driver[] = [];
  if (sums.length > 1) {
    drivers.push({
      impact: Math.max(...sums) - Math.min(...sums),
      title: `Looks back ${days} days`,
      why: '“Stored as weight” is the weight change spread over the days it looks back. Fewer days magnify any swing.',
      chart: <LookBack b={b} />,
      note: 'Each row is the whole sum worked out again, looking back that many days.',
    });
  }
  if (b.trendChange != null) {
    drivers.push({
      impact: Math.abs(stored),
      title: `Weight ${b.trendChange >= 0 ? 'rose' : 'fell'} ${kg(b.trendChange)} kg`,
      why: fast
        ? `${kgADay.toFixed(2)} kg a day is faster than fat can change. It’s usually water, salt, or a different scale or time of day.`
        : 'Your weigh-ins and smoothed weight over the days it looks back.',
      chart: <WeighIns inputs={inputs} />,
      chip: fast ? 'Likely water' : undefined,
    });
  }
  drivers.push({
    impact: mixShare * Math.abs((b.prior ?? 0) - (b.observedUsed ?? b.prior ?? 0)),
    title: `${inputs.filter((d) => (d.weight ?? 0) > 0).length} of ${inputs.length} days logged`,
    why: `${percent(b.coverage)} counted, against the ${percent(b.minCoverage)} it needs to trust this week’s sum fully. Days filled in later count half.`,
    chart: <DaySquares inputs={inputs} />,
    note: 'Solid: logged · dashed: filled in later · faint: not logged',
  });
  drivers.sort((a, c) => c.impact - a.impact);
  return (
    <section className={styles.section}>
      <p className="label">What&rsquo;s driving this week&rsquo;s result</p>
      <ol className={styles.drivers}>
        {drivers.map((d, i) => (
          <li key={d.title} className={i === 0 ? styles.driverFirst : undefined}>
            <p className={styles.driverHead}>
              <strong>{d.title}</strong>
              <span className={styles.effect}>
                {i === 0 ? 'Biggest effect' : d.impact >= 50 ? 'Some effect' : 'Little effect'}
              </span>
              {d.chip && <span className={styles.chip}>{d.chip}</span>}
            </p>
            <p className="muted caption">{d.why}</p>
            {d.chart}
            {d.note && <p className="muted caption">{d.note}</p>}
          </li>
        ))}
      </ol>
    </section>
  );
}

/** The sum worked out looking back other numbers of days: what's stored a day, and the resting burn it leaves. */
function LookBack({ b }: { b: Bmr }) {
  const rows = (b.lookBack ?? []).filter((r) => r.sum != null);
  const top = Math.max(...rows.map((r) => Math.abs(r.sum ?? 0)), 1);
  return (
    <table className={styles.lookBack}>
      <tbody>
        {rows.map((r) => (
          <tr key={r.days} className={r.yours ? styles.yours : undefined}>
            <th scope="row">{r.yours ? `${r.days} days (yours)` : `${r.days} days`}</th>
            <td className={styles.num}>{kcal(r.stored)} stored a day</td>
            <td className={styles.lookBackBar}>
              <span
                style={{ width: `${(100 * Math.max(0, r.sum ?? 0)) / top}%` }}
                className={sideOf({ ...b, observed: r.sum }) === 0 ? styles.barPlain : styles.barFlagged}
              />
            </td>
            <td className={styles.num}>{kcal(r.sum)} resting</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

const SMALL_WIDTH = 300;
const SMALL_HEIGHT = 70;

/** Weigh-ins as dots and the smoothed weight as a line over the days it looks back. */
function WeighIns({ inputs }: { inputs: InputDay[] }) {
  const values = inputs.flatMap((d) => [d.weighIn, d.trend]).filter((v): v is number => v != null);
  if (values.length < 2) return null;
  const lo = Math.min(...values);
  const hi = Math.max(...values);
  const pad = hi - lo < 1e-6 ? 0.5 : (hi - lo) * 0.15;
  const step = SMALL_WIDTH / inputs.length;
  const x = (i: number) => step * (i + 0.5);
  const y = (v: number) => SMALL_HEIGHT - 6 - ((v - lo + pad) / (hi - lo + 2 * pad)) * (SMALL_HEIGHT - 12);
  const path = inputs
    .map((d, i) => (d.trend == null ? null : `${x(i).toFixed(1)},${y(d.trend).toFixed(1)}`))
    .filter((p): p is string => p != null)
    .map((p, i) => `${i === 0 ? 'M' : 'L'}${p}`)
    .join(' ');
  return (
    <svg className={styles.small} viewBox={`0 0 ${SMALL_WIDTH} ${SMALL_HEIGHT}`} aria-hidden="true">
      <path d={path} className={styles.weightLine} />
      {inputs.map((d, i) =>
        d.weighIn == null ? null : (
          <circle key={i} cx={x(i)} cy={y(d.weighIn)} r={3} className={styles.weighIn} />
        ),
      )}
    </svg>
  );
}

/** The days it looked back over: logged, filled in later, or missing. */
function DaySquares({ inputs }: { inputs: InputDay[] }) {
  return (
    <div className={styles.squares} aria-hidden="true">
      {inputs.map((d, i) => (
        <span
          key={i}
          title={d.date}
          className={
            (d.weight ?? 0) >= 1
              ? styles.squareLogged
              : (d.weight ?? 0) > 0
                ? styles.squareLater
                : styles.squareNone
          }
        />
      ))}
    </div>
  );
}

interface PathStep {
  value: number;
  title: string;
  sub: string;
  warning?: boolean;
}

export function pathSteps(b: Bmr): PathStep[] {
  if (b.estimate == null || (b.observed == null && b.previous == null)) return [];
  const steps: PathStep[] = [];
  const side = sideOf(b);
  if (b.observed != null) {
    steps.push({
      value: b.observed,
      title: `The sum says ${kcal(b.observed)}`,
      sub:
        side < 0
          ? 'Below the expected range'
          : side > 0
            ? 'Above the expected range'
            : 'In the expected range',
      warning: side !== 0,
    });
    if (b.held && b.observedUsed != null) {
      steps.push({
        value: b.observedUsed,
        title: `Held to the range: ${kcal(b.observedUsed)}`,
        sub: 'One odd week can only count at the edge',
      });
    }
  }
  const lambda = b.lambda ?? 1;
  if (b.raw != null && b.prior != null && lambda < 1) {
    steps.push({
      value: b.raw,
      title: `Mixed: ${kcal(b.raw)}`,
      sub: `${percent(lambda)} this week, ${percent(1 - lambda)} your starting figure of ${kcal(b.prior)}`,
    });
  }
  if (b.previous != null) {
    steps.push({
      value: b.estimate,
      title: `Moves ${percent(b.smoothingBeta)} of the way: ${kcal(b.estimate)}`,
      sub: `From yesterday’s ${kcal(b.previous)}, so it changes gradually`,
    });
  }
  return steps;
}

/** How the week's sum becomes today's figure, one step to a row. */
function Path({ b, steps }: { b: Bmr; steps: PathStep[] }) {
  return (
    <section className={styles.section}>
      <p className="label">
        From {kcal(b.observed ?? b.raw ?? b.previous)} to today&rsquo;s {kcal(b.estimate)}
      </p>
      <ol className={styles.path}>
        {steps.map((s, i) => (
          <li key={i} className={s.warning ? styles.warning : undefined}>
            <strong>{s.title}</strong>
            <span className="muted caption">{s.sub}</span>
          </li>
        ))}
      </ol>
    </section>
  );
}

const WIDTH = 300;
const HEIGHT = 150;
const LABELS = 40;

/** The last four weeks: resting burn as a line, each day's sum as a dot (amber where held), the expected range shaded. */
function History({ b }: { b: Bmr }) {
  const days = b.history ?? [];
  const counted = (v: number | null | undefined) => {
    if (v == null) return null;
    if (b.bandLow == null || b.bandHigh == null) return v;
    return Math.min(Math.max(v, b.bandLow), b.bandHigh);
  };
  const values = [...days.flatMap((d) => [d.estimate, counted(d.observed)]), b.prior, b.bandLow].filter(
    (v): v is number => v != null,
  );
  if (values.length === 0) return null;
  const lo = Math.floor((Math.min(...values) - 50) / 200) * 200;
  const hi = Math.ceil((Math.max(...values) + 50) / 200) * 200;
  const top = 8;
  const bottom = HEIGHT - 18;
  const right = WIDTH - LABELS;
  const step = right / days.length;
  const x = (i: number) => step * (i + 0.5);
  const y = (v: number) => bottom - ((v - lo) / Math.max(1, hi - lo)) * (bottom - top);
  const path = days
    .map((d, i) => (d.estimate == null ? null : `${x(i).toFixed(1)},${y(d.estimate).toFixed(1)}`))
    .filter((p): p is string => p != null)
    .map((p, i) => `${i === 0 ? 'M' : 'L'}${p}`)
    .join(' ');
  const caption =
    'The line is your resting burn. Dots are each day’s sum after the range check, amber where it was held. Shaded: the expected range.';
  const bandTop = b.bandHigh == null ? top : Math.max(top, y(b.bandHigh));
  return (
    <section className={styles.section}>
      <p className="label">Last 4 weeks</p>
      <figure className={styles.chart}>
        <svg viewBox={`0 0 ${WIDTH} ${HEIGHT}`} role="img" aria-label={`Chart: ${caption}`}>
          {b.bandLow != null && (
            <rect
              x={0}
              y={bandTop}
              width={right}
              height={Math.max(0, y(b.bandLow) - bandTop)}
              className={styles.band}
            />
          )}
          <line x1={0} x2={right} y1={bottom} y2={bottom} className={styles.grid} />
          {b.prior != null && (
            <line x1={0} x2={right} y1={y(b.prior)} y2={y(b.prior)} className={styles.priorLine} />
          )}
          <path d={path} className={styles.bmrLine} />
          {days.map((d, i) => {
            const v = counted(d.observed);
            return v == null ? null : (
              <circle key={i} cx={x(i)} cy={y(v)} r={2.8} className={d.held ? styles.heldDot : styles.sumDot}>
                <title>{`${d.date}: ${kcal(d.observed)}`}</title>
              </circle>
            );
          })}
          <text x={right + 6} y={y(hi) + 4} className={styles.tick}>
            {kcal(hi)}
          </text>
          <text x={right + 6} y={y(lo) + 4} className={styles.tick}>
            {kcal(lo)}
          </text>
          {b.prior != null && (
            <text x={right + 6} y={y(b.prior) + 4} className={styles.tick}>
              start
            </text>
          )}
          <DayTicks from={days[0]?.date} to={days[days.length - 1]?.date} right={right} y={HEIGHT - 2} />
        </svg>
        <figcaption className="muted caption">{caption}</figcaption>
      </figure>
    </section>
  );
}
