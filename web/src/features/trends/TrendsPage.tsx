import { useMemo, useState } from 'react';
import { useSearchParams } from 'react-router';
import { ArrowDown, ArrowUp, Copy, Download, X } from 'lucide-react';
import { addDays, isoDate, parseIsoDate, today } from '../../lib/dates';
import { figureText } from '../../lib/figures';
import { usePanel } from '../../shell/panel';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { Brush } from './Brush';
import { catalog, labelOf, MAX_METRICS, SLOTS } from './catalog';
import { DayWorking } from './DayWorking';
import { useHistory, useMeasurementTypes, useTrends } from './data';
import { MetricPicker } from './MetricPicker';
import { PERIODS, previousWindow, readRange, windowOf, writeRange, type Period } from './range';
import { pointsOf, type Series } from './series';
import { rowsOf, sortRows, toDelimited, type Grain } from './table';
import { TrendChart } from './TrendChart';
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

  const series: Series[] = metrics.map((metric, slot) => ({
    metric,
    slot,
    label: trends[slot]?.data?.label ?? labelOf(metric, all),
    unit: trends[slot]?.data?.unit ?? null,
    points: pointsOf(trends[slot]?.data),
    previous: compare ? pointsOf(previous[slot]?.data, shift) : undefined,
  }));

  const pin = (iso: string) => {
    update((next) => next.set('day', iso));
    const date = parseIsoDate(iso)!;
    panel.showDetails({
      key: `trends:${iso}`,
      label: `Working for ${iso}`,
      content: <DayWorking iso={iso} date={date} series={series} />,
    });
  };

  return (
    <Page title="Trends">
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
                  {trend?.latest != null && (
                    <span className="muted">{figureText(s.metric, trend.latest, trend.unit)}</span>
                  )}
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
              <MetricPicker all={all} chosen={metrics} onAdd={(metric) => setMetrics([...metrics, metric])} />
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
          <Summary series={series} trends={trends.map((t) => t.data)} />
        </GlassCard>
        {series.length > 0 && (
          <TableCard series={series} grain={grain} onGrain={(g) => update((next) => next.set('table', g))} />
        )}
      </div>
    </Page>
  );
}

function Summary({
  series,
  trends,
}: {
  series: Series[];
  trends: (import('./data').TrendResponse | undefined)[];
}) {
  return (
    <dl className={styles.summary}>
      {series.map((s, index) => {
        const trend = trends[index];
        if (!trend) return null;
        return (
          <div key={s.metric}>
            <dt className="muted">{s.label}</dt>
            <dd>
              Change{' '}
              {trend.change == null
                ? '–'
                : `${trend.change > 0 ? '+' : ''}${figureText(s.metric, trend.change, trend.unit)}`}
              {trend.slopePerWeek != null &&
                ` · ${figureText(s.metric, trend.slopePerWeek, trend.unit)} a week`}
              <span className="muted"> · {Math.round((trend.coverage ?? 0) * 100)}% of days have data</span>
            </dd>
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
  const [copied, setCopied] = useState(false);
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

  async function copy() {
    try {
      await navigator.clipboard.writeText(toDelimited(series, rows, grain, '\t'));
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      setCopied(false);
    }
  }

  function download() {
    // Saved only when asked, straight to a file: nothing is kept in the browser (FR-WEB-10, FR-WEB-11).
    const blob = new Blob([toDelimited(series, rows, grain, ',')], { type: 'text/csv' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `relentless-trends-${isoDate(new Date())}.csv`;
    link.click();
    URL.revokeObjectURL(url);
  }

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
        <Button icon={<Copy aria-hidden />} onClick={() => void copy()}>
          {copied ? 'Copied' : 'Copy'}
        </Button>
        <Button icon={<Download aria-hidden />} onClick={download}>
          Download CSV
        </Button>
      </header>
      <div className={styles.tableScroll}>
        <table className={styles.table}>
          <thead>
            <tr>
              {header(-1, grain === 'week' ? 'Week of' : 'Date')}
              {series.map((s, index) => header(index, s.unit ? `${s.label} (${s.unit})` : s.label))}
            </tr>
          </thead>
          <tbody>
            {rows.map((row) => (
              <tr key={row.key}>
                <th scope="row">{dateFormat.format(row.date)}</th>
                {row.values.map((value, index) => (
                  <td key={index} className={styles.num}>
                    {value == null ? '' : figureText(series[index]!.metric, value, null)}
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
