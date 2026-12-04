import { scaleLinear, scaleTime } from 'd3-scale';
import { line } from 'd3-shape';
import { parseIsoDate } from '../../lib/dates';
import { figureText } from '../../lib/figures';
import { GlassCard } from '../../ui/GlassCard';
import { ExplanationView } from './ExplanationView';
import { useExplanation, type Explanation } from './data';
import styles from './Trends.module.css';
import { WorkingCoach } from './WorkingCoach';
import { PictureHistory } from './WorkingPicture';

const WIDTH = 300;
const HEIGHT = 110;
const shortDay = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });
const longDay = new Intl.DateTimeFormat('en-AU', { weekday: 'long', day: 'numeric', month: 'long' });

/**
 * How a measurement's trend is worked out on a day (FR-TRD-06), pictures first: the sum as tiles,
 * the readings it used against the trend they made, then the words and the settings behind it.
 */
export function TrendWorking({
  metric,
  figure,
  date,
  unit,
}: {
  metric: string;
  figure: string;
  date: string;
  unit: string | null;
}) {
  const explanation = useExplanation(figure, date);
  if (explanation.isPending) return <p className="muted">Working it out…</p>;
  if (explanation.isError) return <p className="muted">The working couldn’t be loaded.</p>;
  const e = explanation.data;
  const step = (symbol: string) => e.steps?.find((s) => s.symbol === symbol)?.value ?? null;
  const alpha = step('α');
  if (alpha == null) return <ExplanationView explanation={e} />;
  const before = step('T(yesterday)');
  const reading = step('W');
  const trend = step('T');
  // The working is in the unit the server works in (kg for a weight), whatever the chart shows.
  const own = e.unit ?? unit;
  const text = (value: number | null) => figureText(metric, value, own);

  return (
    <div className={styles.trendWorking}>
      <p className="label">The sum</p>
      {reading == null || before == null ? (
        <div className={styles.equation}>
          <Tile label="Trend the day before" value={text(before ?? trend)} />
          <span className={styles.operator}>→</span>
          <Tile label="No reading, so it holds" value={text(trend)} strong />
        </div>
      ) : (
        <div className={styles.equation}>
          <Tile label="Trend the day before" value={text(before)} />
          <span className={styles.operator}>+</span>
          <Tile
            label={`${Math.round(alpha * 100)}% of the gap to the reading`}
            value={`${alpha} × (${figureText(metric, reading, null)} − ${figureText(metric, before, null)})`}
          />
          <span className={styles.operator}>=</span>
          <Tile label="Trend" value={text(trend)} strong />
        </div>
      )}
      <p className="label">The readings it used</p>
      <InputsChart explanation={e} metric={metric} unit={own} />
      {e.picture && (e.picture.history ?? []).filter((d) => d.value != null).length > 1 && (
        <PictureHistory picture={e.picture} figure={e.figure} unit={own} />
      )}
      {e.summary && <p>{e.summary}</p>}
      <p className="muted caption">
        A reading is a weigh-in or measurement you took. The trend is worked out from them, so it’s shown
        apart and only on days with a reading. With no reading for a while, the trend just holds, so the chart
        doesn’t draw it across a gap of more than two weeks.
      </p>
      {(e.settings?.length ?? 0) > 0 && (
        <GlassCard className={styles.settingsUsed}>
          <p className="label">Settings it used</p>
          <dl>
            {e.settings!.map((s) => (
              <div key={s.key}>
                <dt>{s.description || s.key}</dt>
                <dd>{String(s.value)}</dd>
              </div>
            ))}
          </dl>
          <p className="muted caption">Change them in Calculations on the phone.</p>
        </GlassCard>
      )}
      <WorkingCoach explanation={e} />
      <details className={styles.explanation}>
        <summary>The formula</summary>
        {e.formula && <pre className={styles.formula}>{e.formula}</pre>}
        {e.worked && <pre className={styles.formula}>{e.worked}</pre>}
      </details>
    </div>
  );
}

function Tile({ label, value, strong = false }: { label: string; value: string; strong?: boolean }) {
  return (
    <div className={`${styles.tile} ${strong ? styles.tileStrong : ''}`}>
      <span className="muted caption">{label}</span>
      <strong>{value}</strong>
    </div>
  );
}

/** The readings in the trend's look-back as points, and the trend through them as a line. */
function InputsChart({
  explanation,
  metric,
  unit,
}: {
  explanation: Explanation;
  metric: string;
  unit: string | null;
}) {
  const inputs = (explanation.inputs ?? [])
    .map((i) => ({ date: parseIsoDate(i.date), value: i.weighIn ?? i.value ?? null, trend: i.trend ?? null }))
    .filter((i): i is { date: Date; value: number | null; trend: number | null } => i.date != null);
  const from = parseIsoDate(explanation.window?.from);
  const to = parseIsoDate(explanation.window?.to);
  if (inputs.length === 0 || !from || !to) {
    return <p className="muted">No readings in the {explanation.window?.days ?? 14} days to this one.</p>;
  }
  const values = inputs.flatMap((i) => [i.value, i.trend]).filter((v): v is number => v != null);
  const low = Math.min(...values);
  const high = Math.max(...values);
  const pad = low === high ? 1 : (high - low) * 0.15;
  const x = scaleTime()
    .domain([from, to])
    .range([10, WIDTH - 10]);
  const y = scaleLinear()
    .domain([low - pad, high + pad])
    .range([HEIGHT - 22, 8]);
  const path = line<(typeof inputs)[number]>()
    .defined((i) => i.trend != null)
    .x((i) => x(i.date))
    .y((i) => y(i.trend!));
  const last = inputs[inputs.length - 1]!;
  return (
    <figure className={styles.inputsChart}>
      <svg
        viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
        role="img"
        aria-label={`${inputs.length} readings from ${shortDay.format(from)} to ${shortDay.format(to)}, with the trend through them`}
      >
        <path d={path(inputs) ?? ''} className={styles.inputsTrend} />
        {inputs.map((i) =>
          i.value == null ? null : (
            <circle
              key={i.date.getTime()}
              cx={x(i.date)}
              cy={y(i.value)}
              r={3.5}
              className={styles.inputsDot}
            />
          ),
        )}
        <text x={10} y={HEIGHT - 4} className={styles.tick}>
          {shortDay.format(from)}
        </text>
        <text x={WIDTH - 10} y={HEIGHT - 4} className={styles.tick} textAnchor="end">
          {shortDay.format(to)}
        </text>
      </svg>
      <figcaption className="muted caption">
        Points are readings; the line is the trend. Last reading {figureText(metric, last.value, unit)} on{' '}
        {longDay.format(last.date)}.
      </figcaption>
    </figure>
  );
}
