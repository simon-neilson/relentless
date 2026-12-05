import { useMemo, useState, type ReactNode } from 'react';
import { Link, useSearchParams } from 'react-router';
import { ArrowDown, ArrowUp, Calculator, Info, PersonStanding, X } from 'lucide-react';
import { addDays, isoDate, parseIsoDate, today } from '../../lib/dates';
import { figureText } from '../../lib/figures';
import { usePanel } from '../../shell/panel';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { TableActions } from '../../ui/TableActions';
import { Brush } from './Brush';
import { catalog, labelOf, MAX_METRICS, SLOTS, workingFigure } from './catalog';
import { DayWorking } from './DayWorking';
import { useHistory, useMeasurementTypes, useNormals, useTrends } from './data';
import { useGoalsLayout } from '../goals/data';
import { MetricFlag, SourceLine } from '../metrics/MetricFlag';
import { useMetricStates } from '../metrics/states';
import { MetricPicker } from './MetricPicker';
import { PERIODS, previousWindow, readRange, windowOf, writeRange, type Period } from './range';
import { hasTrend, latestReading, pointsOf, readingsOf, type Series } from './series';
import { columnHeading, columnsOf, rowsOf, sortRows, toDelimited, type Grain } from './table';
import { TrendChart } from './TrendChart';
import { TrendWorking } from './TrendWorking';
import styles from './Trends.module.css';

const DEFAULT_METRICS = ['measurement.weight', 'intake.kcal'];
const shortDate = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short', year: 'numeric' });

/**
 * The Trends workbench (WEB.md §4, FR-WEB-09): several metrics on one chart, a range brush, compare
 * with the period before, and every value in a table to copy or download. The address holds the
 * metrics and the range, so a refresh or a shared tab lands in the same place.
 */
export default function TrendsPage() {
  const [params, setParams] = useSearchParams();
  const panel = usePanel();
  const types = useMeasurementTypes();
  const all = useMemo(() => catalog(types.data?.types ?? []), [types.data]);
  // Where each metric comes from and whether it's arriving (SPEC §4.28).
  const states = useMetricStates(all.slice(0, 80).map((m) => m.metric));
  const stateOf = (metric: string) => states.data?.byMetric[metric];
  const hub = states.data?.hub ?? 'Health Connect';
  const labels = Object.fromEntries(all.map((m) => [m.metric, m.label]));

  const metrics = (params.get('metrics')?.split(',').filter(Boolean) ?? DEFAULT_METRICS).slice(
    0,
    MAX_METRICS,
  );
  const range = readRange(params);
  const compare = params.get('compare') === '1';
  const grain: Grain = params.get('table') === 'week' ? 'week' : 'day';
  const pinned = parseIsoDate(params.get('day')) ? params.get('day') : null;

  const update = (change: (next: URLSearchParams) => void) => {
    const next = new URLSearchParams(params);
    change(next);
    setParams(next, { replace: true });
  };
  const setMetrics = (list: string[]) => update((next) => next.set('metrics', list.join(',')));

  const window = windowOf(range);
  const trends = useTrends(metrics, window);
  const loaded = trends.find((t) => t.data?.window)?.data?.window;
  const from = parseIsoDate(loaded?.from) ?? addDays(today(), -89);
  const to = parseIsoDate(loaded?.to) ?? today();
  const before = compare && loaded ? previousWindow(from, to) : null;
  const previous = useTrends(metrics, before);
  const shift = Math.round((to.getTime() - from.getTime()) / 86_400_000) + 1;
  const history = useHistory(metrics[0]);
  // In the Goals layout this is Everything else, with your normal behind each line (FR-GOAL-15).
  const goalsLayout = useGoalsLayout();
  const showNormal = goalsLayout && params.get('normal') !== '0';
  const normals = useNormals(metrics, isoDate(today()), goalsLayout).data?.normals ?? [];
  const normalOf = (metric: string) => {
    const n = normals.find((x) => x.metric === metric);
    return showNormal && n?.low != null && n.high != null ? { low: n.low, high: n.high } : undefined;
  };

  const series: Series[] = metrics.map((metric, slot) => ({
    metric,
    slot,
    label: trends[slot]?.data?.label ?? labelOf(metric, all),
    unit: trends[slot]?.data?.unit ?? null,
    points: pointsOf(trends[slot]?.data),
    previous: compare ? pointsOf(previous[slot]?.data, shift) : undefined,
    normal: normalOf(metric),
  }));

  const pin = (iso: string, focus?: string) => {
    update((next) => next.set('day', iso));
    const date = parseIsoDate(iso)!;
    panel.showDetails({
      key: `trends:${iso}:${focus ?? ''}`,
      label: `${shortDate.format(date)} on the chart`,
      content: (
        <DayWorking
          iso={iso}
          date={date}
          focus={focus}
          metrics={series.map((s) => ({ metric: s.metric, label: s.label }))}
        />
      ),
    });
  };

  /** How a measurement's trend is worked out, on the day of its newest reading. */
  const explainTrend = (s: Series) => {
    const figure = workingFigure(s.metric);
    const day =
      latestReading(s.points)?.iso ?? latestReading(history.data ? pointsOf(history.data) : [])?.iso;
    if (!figure || !day) return;
    panel.showDetails({
      key: `trends:trend:${s.metric}`,
      label: `How the ${s.label.toLowerCase()} trend works`,
      content: (
        <div className={styles.working}>
          <p className="label">{s.label} trend</p>
          <TrendWorking metric={s.metric} figure={figure} date={day} unit={s.unit} />
        </div>
      ),
    });
  };

  return (
    <Page
      title={goalsLayout ? 'Everything else' : 'Trends'}
      actions={
        <>
          <Link to="/trends/estimates" className={styles.photosLink}>
            <Calculator aria-hidden />
            Estimates
          </Link>
          <Link to="/trends/photos" className={styles.photosLink}>
            <PersonStanding aria-hidden />
            Body photos
          </Link>
        </>
      }
    >
      <div className={styles.workbench}>
        <GlassCard className={styles.chartCard} aria-label="Chart">
          <div className={styles.controls}>
            <Segmented
              label="Period"
              segments={[
                ...PERIODS,
                ...(range.period === 'custom' ? [{ value: 'custom' as const, label: 'Custom' }] : []),
              ]}
              value={range.period}
              onChange={(period: Period) => update((next) => writeRange(next, { period }))}
            />
            <span className="muted">
              {shortDate.format(from)} to {shortDate.format(to)}
            </span>
            <label className={styles.toggle}>
              <input
                type="checkbox"
                checked={compare}
                onChange={(event) =>
                  update((next) => (event.target.checked ? next.set('compare', '1') : next.delete('compare')))
                }
              />
              Compare with the {shift} days before
            </label>
            {goalsLayout && normals.length > 0 && (
              <label className={styles.toggle}>
                <input
                  type="checkbox"
                  checked={showNormal}
                  onChange={(event) =>
                    update((next) => (event.target.checked ? next.delete('normal') : next.set('normal', '0')))
                  }
                />
                Your normal
              </label>
            )}
          </div>
          <ul className={styles.legend} aria-label="Metrics on the chart">
            {series.map((s) => {
              const slot = SLOTS[s.slot % SLOTS.length]!;
              const trend = trends[s.slot]?.data;
              return (
                <li key={s.metric} className={styles.chip} style={{ color: slot.colour }}>
                  <svg width="22" height="8" aria-hidden>
                    <line
                      x1="0"
                      x2="22"
                      y1="4"
                      y2="4"
                      stroke="currentColor"
                      strokeWidth="2.5"
                      strokeDasharray={slot.dash}
                    />
                  </svg>
                  <span className={styles.chipLabel}>{s.label}</span>
                  <ChipFigure series={s} latest={trend?.latest ?? null} />
                  {stateOf(s.metric)?.state === 'LATE' && <MetricFlag view={stateOf(s.metric)!} hub={hub} />}
                  {trends[s.slot]?.isError && <span className="muted">couldn’t load</span>}
                  <button
                    type="button"
                    className={styles.chipRemove}
                    aria-label={`Take ${s.label} off the chart`}
                    onClick={() => setMetrics(metrics.filter((m) => m !== s.metric))}
                  >
                    <X aria-hidden />
                  </button>
                </li>
              );
            })}
            <li>
              <MetricPicker
                all={all}
                chosen={metrics}
                states={states.data?.byMetric}
                onAdd={(metric) => setMetrics([...metrics, metric])}
              />
            </li>
          </ul>
          {series.length === 0 ? (
            <p className={`muted ${styles.empty}`}>Add a metric to chart it.</p>
          ) : (
            <TrendChart series={series} from={from} to={to} pinned={pinned} onPin={pin} />
          )}
          {history.data && (
            <Brush
              history={pointsOf(history.data)}
              from={from}
              to={to}
              onChange={(start, end) =>
                update((next) => writeRange(next, { period: 'custom', from: start, to: end }))
              }
            />
          )}
          <Summary
            series={series}
            trends={trends.map((t) => t.data)}
            onExplain={explainTrend}
            source={(metric) => {
              const view = stateOf(metric);
              return view ? <SourceLine view={view} hub={hub} labels={labels} /> : null;
            }}
          />
        </GlassCard>
        {series.length > 0 && (
          <TableCard series={series} grain={grain} onGrain={(g) => update((next) => next.set('table', g))} />
        )}
      </div>
    </Page>
  );
}

/**
 * A metric's figure on its chip. A measurement shows its newest reading, with the trend named as
 * such beside it, so a smoothed figure never passes for a weigh-in.
 */
function ChipFigure({ series, latest }: { series: Series; latest: number | null }) {
  if (!hasTrend(series.points)) {
    return latest == null ? null : (
      <span className="muted">{figureText(series.metric, latest, series.unit)}</span>
    );
  }
  const reading = latestReading(series.points);
  return (
    <span className="muted">
      {reading && figureText(series.metric, reading.value, series.unit)}
      {reading && latest != null && ' · '}
      {latest != null && `trend ${figureText(series.metric, latest, series.unit)}`}
    </span>
  );
}

const dayMonth = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });

/**
 * A few words after the readings while few stand behind the trend since it last started again
 * (FR-COACH-13): it's used, and said to be early. Nothing once it's firm.
 */
export function earlyRead(trend: import('./data').TrendResponse): string {
  const confidence = trend.confidence;
  if (!confidence) return '';
  const restarted =
    trend.restartedOn && trend.window?.from && trend.restartedOn > trend.window.from
      ? `, trend started again ${dayMonth.format(new Date(`${trend.restartedOn}T00:00:00`))}`
      : '';
  if (confidence.tier === 'EARLY') return ` · early read${restarted}`;
  if (confidence.tier === 'FEW') return ` · too few readings for a direction yet${restarted}`;
  return restarted ? ` · ${restarted.slice(2)}` : '';
}

/** Each metric's change in the period, with its working where the server has one (FR-TRD-06). */
export function Summary({
  series,
  trends,
  onExplain,
  source,
}: {
  series: Series[];
  trends: (import('./data').TrendResponse | undefined)[];
  onExplain: (series: Series) => void;
  /** Where each metric's figures come from (FR-MET-01). */
  source: (metric: string) => ReactNode;
}) {
  return (
    <dl className={styles.summary}>
      {series.map((s, index) => {
        const trend = trends[index];
        if (!trend) return null;
        const measured = hasTrend(s.points);
        const change =
          trend.change == null
            ? '–'
            : `${trend.change > 0 ? '+' : ''}${figureText(s.metric, trend.change, trend.unit)}`;
        const slope =
          trend.slopePerWeek != null
            ? ` · ${figureText(s.metric, trend.slopePerWeek, trend.unit)} a week`
            : '';
        if (measured) {
          const reading = latestReading(s.points);
          const count = readingsOf(s.points).length;
          return (
            <div key={s.metric}>
              <dt className="muted">{s.label}</dt>
              <dd>
                {reading
                  ? `Last reading ${figureText(s.metric, reading.value, s.unit)} on ${dayMonth.format(reading.date)}`
                  : 'No readings in this period'}
              </dd>
              <dd>
                Trend change {change}
                {slope}
                <span className="muted">
                  {' '}
                  · {count} {count === 1 ? 'reading' : 'readings'} ({Math.round((trend.coverage ?? 0) * 100)}%
                  of days){earlyRead(trend)}
                </span>
              </dd>
              {source(s.metric) && <dd>{source(s.metric)}</dd>}
              {workingFigure(s.metric) && (
                // Only figures with their own working get the link: a trend without one (a daily
                // total such as steps) would open nothing.
                <dd>
                  <button type="button" className={styles.linkButton} onClick={() => onExplain(s)}>
                    <Info aria-hidden />
                    How the trend is worked out
                  </button>
                </dd>
              )}
            </div>
          );
        }
        return (
          <div key={s.metric}>
            <dt className="muted">{s.label}</dt>
            <dd>
              Change {change}
              {slope}
              <span className="muted"> · {Math.round((trend.coverage ?? 0) * 100)}% of days have data</span>
            </dd>
            {source(s.metric) && <dd>{source(s.metric)}</dd>}
          </div>
        );
      })}
    </dl>
  );
}

function TableCard({
  series,
  grain,
  onGrain,
}: {
  series: Series[];
  grain: Grain;
  onGrain: (grain: Grain) => void;
}) {
  const [sort, setSort] = useState<{ column: number; descending: boolean }>({ column: -1, descending: true });
  const columns = columnsOf(series);
  const rows = sortRows(rowsOf(series, grain), sort.column, sort.descending);
  const header = (column: number, label: string) => {
    const active = sort.column === column;
    return (
      <th
        key={column}
        scope="col"
        aria-sort={active ? (sort.descending ? 'descending' : 'ascending') : 'none'}
        className={column >= 0 ? styles.num : undefined}
      >
        <button
          type="button"
          className={styles.sortButton}
          onClick={() => setSort({ column, descending: active ? !sort.descending : true })}
        >
          {label}
          {active && (sort.descending ? <ArrowDown aria-hidden /> : <ArrowUp aria-hidden />)}
        </button>
      </th>
    );
  };

  const dateFormat = new Intl.DateTimeFormat('en-AU', {
    weekday: grain === 'day' ? 'short' : undefined,
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  });
  return (
    <GlassCard className={styles.tableCard} aria-labelledby="trends-table">
      <header className={styles.tableHead}>
        <h2 id="trends-table">Every {grain}</h2>
        <Segmented
          label="Rows"
          size="small"
          segments={[
            { value: 'day', label: 'Days' },
            { value: 'week', label: 'Weeks' },
          ]}
          value={grain}
          onChange={onGrain}
        />
        <span className={styles.grow} />
        <TableActions
          text={(separator) => toDelimited(series, rows, grain, separator)}
          fileName="relentless-trends"
        />
      </header>
      <div className={styles.tableScroll}>
        <table className={styles.table}>
          <thead>
            <tr>
              {header(-1, grain === 'week' ? 'Week of' : 'Date')}
              {columns.map((column, index) => header(index, columnHeading(column)))}
            </tr>
          </thead>
          <tbody>
            {rows.map((row) => (
              <tr key={row.key}>
                <th scope="row">{dateFormat.format(row.date)}</th>
                {row.values.map((value, index) => (
                  <td key={index} className={styles.num}>
                    {value == null ? '' : figureText(columns[index]!.series.metric, value, null)}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </GlassCard>
  );
}
